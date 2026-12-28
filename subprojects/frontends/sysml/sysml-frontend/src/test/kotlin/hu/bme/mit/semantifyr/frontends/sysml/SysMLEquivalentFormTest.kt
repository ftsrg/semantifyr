/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactKind
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.portfolios.Portfolios
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readLines

class SysMLEquivalentFormTest {

    companion object {
        private val helper = SysMLv2FrontendTestHelper()
        private val compiler = SemantifyrCompiler(OxstsStandaloneSetup().createInjectorAndDoEMFRegistration(), ArtifactConfig.NONE.withEnabled(ArtifactKind.FlattenedModel))
        private val artifactRoot = SysMLv2FrontendTestHelper.testArtifactRoot(SysMLEquivalentFormTest::class.java)
        private val model = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLEquivalentFormTest", "equivalent_forms.sysml")

        private val frontends = SysMLv2Variant.entries.associateWith {
            helper.buildFrontend(model, Portfolios.SmartFull, artifactRoot.resolve(it.name.lowercase()), it)
        }
    }

    @ParameterizedTest
    @CsvSource(
        "SourcesShort, SourcesNamed",
        "ExhibitNamesItsState, ExhibitDeclaresItsState",
        "ExhibitNamesAnInheritedState, ExhibitDeclaresItsState",
        "SubjectOfTheRequirement, SubjectOfTheCase",
        "SubjectOfTheObjective, SubjectOfTheCase",
    )
    fun `a form that leaves something to the library flattens as the one that writes it`(left: String, written: String) {
        for (variant in SysMLv2Variant.entries) {
            val directory = artifactRoot.resolve(variant.name.lowercase()).resolve(left)

            assertThat(flattenedModelOf(variant, left, directory)).describedAs(variant.name).isEqualTo(flattenedModelOf(variant, written, directory))
        }
    }

    // without the first line, which names the case
    private fun flattenedModelOf(
        variant: SysMLv2Variant,
        caseName: String,
        directory: Path,
    ): List<String> {
        val case = frontends.getValue(variant).verificationCases().single {
            it.qualifiedName.endsWith("::$caseName")
        }
        val flattened = compiler.compile(case.classDeclaration, directory.resolve(caseName)).flattenedModelPath
        return checkNotNull(flattened).readLines().drop(1)
    }
}
