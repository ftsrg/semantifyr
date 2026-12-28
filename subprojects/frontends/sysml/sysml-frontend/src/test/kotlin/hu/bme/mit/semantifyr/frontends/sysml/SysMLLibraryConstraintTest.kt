/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.LocatedPatternViolation
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolation
import hu.bme.mit.semantifyr.compiler.pipeline.utils.pathFromRoot
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.resource.FileExtensionProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.EnumSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories

class SysMLLibraryConstraintTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val loader = injector.getInstance(SemantifyrLoader::class.java)
    private val partStatesFixture = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryConstraintTest", "part_states.semantifyr")
    private val successionsFixture = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryConstraintTest", "successions.semantifyr")
    private val portCapacityFixture = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryConstraintTest", "port_capacity.semantifyr")

    // SysIDE refuses these models before they are mapped
    private val transitionsFixture = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryConstraintTest", "transitions.semantifyr")

    @TempDir
    lateinit var temporaryDirectory: Path

    @ParameterizedTest
    @CsvSource(
        "Default, TwoExhibitedStatesCase",
        "TopDown, TwoExhibitedStatesCase",
        "Fifo, TwoExhibitedStatesCase",
        "Default, TwoPlainStatesCase",
        "TopDown, TwoPlainStatesCase",
        "Fifo, TwoPlainStatesCase",
    )
    fun `a part with two states to perform is one compile error`(variant: SysMLv2Variant, caseName: String) {
        val violation = violationOf(variant, caseName, partStatesFixture) as PatternViolation.Multiplicity

        assertThat(violation.definition.name).isEqualTo("performedState")
        assertThat(pathOf(violation.holder)).isEqualTo("root.system")
    }

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `successions that no order of the actions keeps are one compile error`(variant: SysMLv2Variant) {
        for (caseName in listOf("CyclicSuccessionsCase", "CycleThroughNestedActionsCase", "SuccessionToStartCase")) {
            val violation = violationOf(variant, caseName, successionsFixture) as PatternViolation.ErrorPredicate

            assertThat(violation.definition.name).describedAs(caseName).isEqualTo("cyclicSuccessions")
            assertThat(pathsOf(violation.match.arguments)).describedAs(caseName).containsExactly("root.action")
        }
    }

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `a succession from an action to an action inside it is one compile error`(variant: SysMLv2Variant) {
        val violation = violationOf(variant, "SuccessionIntoItsOwnActionCase", successionsFixture) as PatternViolation.ErrorPredicate

        assertThat(violation.definition.name).isEqualTo("unorderedSuccession")
        assertThat(pathsOf(violation.match.arguments)).containsExactly("root.action.inside")
    }

    @ParameterizedTest
    @CsvSource(
        "TransitionWithoutSourceCase, transitionWithoutSource, before",
        "InitialTriggerCase, initialTrigger, enter",
        "TransitionInParallelCase, transitionInParallel, cross",
    )
    fun `a transition its state cannot have is one compile error in every variant`(
        caseName: String,
        predicate: String,
        transition: String,
    ) {
        for (variant in SysMLv2Variant.entries) {
            val violation = violationOf(variant, caseName, transitionsFixture) as PatternViolation.ErrorPredicate

            assertThat(violation.definition.name).describedAs(variant.name).isEqualTo(predicate)
            assertThat(pathsOf(violation.match.arguments)).describedAs(variant.name).containsExactly("root.behaviour.$transition")
        }
    }

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `an initial transition and a transition with a trigger compile`(variant: SysMLv2Variant) {
        assertThatCode {
            compile(variant, "TransitionsOfAStateCase", transitionsFixture)
        }.doesNotThrowAnyException()
    }

    @Test
    fun `a port of negative capacity is one compile error`() {
        val violation = violationOf(SysMLv2Variant.Fifo, "NegativeCapacityCase", portCapacityFixture) as PatternViolation.ErrorPredicate

        assertThat(violation.definition.name).isEqualTo("negativeCapacity")
        assertThat(pathsOf(violation.match.arguments)).containsExactly("root.system.input")
    }

    private fun violationOf(
        variant: SysMLv2Variant,
        caseName: String,
        fixture: Path,
    ): PatternViolation {
        val exception = assertThrows<LocatedDiagnosticException> {
            compile(variant, caseName, fixture)
        }
        return (exception.diagnostics.single() as LocatedPatternViolation).violation
    }

    private fun compile(
        variant: SysMLv2Variant,
        caseName: String,
        fixture: Path,
    ): FlattenedCompilationContext {
        val extractionDirectory = temporaryDirectory.resolve("library").createDirectories()
        val library = ClasspathBasedOxstsLibrary(injector.getInstance(FileExtensionProvider::class.java), injector.getInstance(ResourceUriProvider::class.java), javaClass.classLoader, variant.resourcePrefix, extractionDirectory)
        val context = loader.startContext()
            .loadLibraryPaths(listOf(library.extractedLibraryPath))
            .loadModelPaths(listOf(fixture))
            .buildAndResolve()
        val case = context.modelResources.flatMap {
            EcoreUtil2.eAllOfType(it.contents.single(), ClassDeclaration::class.java)
        }.single {
            it.name == caseName
        }
        return SemantifyrCompiler(injector, ArtifactConfig.NONE).compile(case, temporaryDirectory.resolve("output"))
    }

    private fun pathsOf(arguments: List<Any>): List<String> {
        return arguments.map {
            pathOf(it as Instance)
        }
    }

    private fun pathOf(instance: Instance): String {
        return instance.pathFromRoot().joinToString(".") {
            it.domain.name
        }
    }
}
