/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.LocatedPatternViolation
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolation
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.VerificationCase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import kotlin.io.path.Path

class SysMLLibraryCheckTest {

    companion object {
        private val helper = SysMLv2FrontendTestHelper()
        private val compiler = SemantifyrCompiler(OxstsStandaloneSetup().createInjectorAndDoEMFRegistration(), ArtifactConfig.NONE)
        private val artifactRoot = SysMLv2FrontendTestHelper.testArtifactRoot(SysMLLibraryCheckTest::class.java)
        private val model = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryCheckTest", "checks.sysml")

        private val frontends = SysMLv2Variant.entries.associateWith {
            helper.buildFrontend(model, Portfolios.SmartFull, artifactRoot.resolve(it.name.lowercase()), it)
        }
    }

    @ParameterizedTest
    @CsvSource(
        "CompositeWithoutInitial, compositeWithoutInitial, WithoutInitial::behaviour::Busy",
        "InitialGuardClosed, initialGuardClosed, ClosedInitial::behaviour::enter",
        "AssignmentToBound, assignmentToBound, BoundAssigned::behaviour::Idle::raise::change",
        "RequiresTwo, severalRequiredConstraints, RequiresTwo::#1::bounded",
        "ObjectiveRequiresTwo, severalRequiredConstraints, ObjectiveRequiresTwo::checked",
        "VerifiesTwo, severalVerifiedRequirements, VerifiesTwo::checked",
        "VerifiesAndRequires, verifiedAndRequired, VerifiesAndRequires::checked",
        "WithoutObjective, nothingRequired, WithoutObjective",
        "RequiresNothing, nothingRequired, RequiresNothing::#1::empty",
        "TemporalBelowAnd, temporalBelowRoot, TemporalBelowAnd::#1::bounded",
        "TemporalInsideTemporal, temporalBelowRoot, TemporalInsideTemporal::#1::bounded",
    )
    suspend fun `a model a check refuses is one error on its SysML element in every variant`(
        caseName: String,
        predicate: String,
        element: String,
    ) {
        for ((variant, frontend) in frontends) {
            val exception = assertThrows<LocatedDiagnosticException> {
                frontend.verify(caseOf(frontend, caseName))
            }

            assertThat(predicatesOf(exception.diagnostics)).describedAs(variant.name).containsExactly(predicate)
            assertThat(exception.message).describedAs(variant.name).startsWith("checks.sysml: $element: ")
        }
    }

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `two regions assigning one attribute are one warning`(variant: SysMLv2Variant) {
        assertThat(predicatesOf(warningsOf(variant, "RegionsAssignOne"))).containsExactly("regionsAssignOne")
    }

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `the same models without the fault compile without an error or a warning`(variant: SysMLv2Variant) {
        for (caseName in listOf("CompositeWithInitial", "LaterGuardClosed", "AssignmentToInitial", "RegionsAssignTwo", "VerifiesOne", "TemporalBelowNegations")) {
            assertThat(warningsOf(variant, caseName)).describedAs(caseName).isEmpty()
        }
    }

    private fun caseOf(frontend: SysMLv2Frontend, caseName: String): VerificationCase {
        return frontend.verificationCases().single {
            it.qualifiedName.endsWith("::$caseName")
        }
    }

    private fun warningsOf(variant: SysMLv2Variant, caseName: String): List<LocatedDiagnostic> {
        val case = caseOf(frontends.getValue(variant), caseName)
        return compiler.compile(case.classDeclaration, artifactRoot.resolve(caseName)).warnings
    }

    private fun predicatesOf(diagnostics: List<LocatedDiagnostic>): List<String> {
        return diagnostics.map {
            when (val violation = (it as LocatedPatternViolation).violation) {
                is PatternViolation.ErrorPredicate -> violation.definition.name
                is PatternViolation.WarningPredicate -> violation.definition.name
                is PatternViolation.Multiplicity -> violation.definition.name
            }
        }
    }
}
