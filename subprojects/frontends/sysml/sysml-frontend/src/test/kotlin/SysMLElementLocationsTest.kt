/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternMatch
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolation
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolationException
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.EcoreUtil2
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

class SysMLElementLocationsTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()

    @TempDir
    lateinit var temporaryDirectory: Path

    private val model = """
        package semantifyr::sysml::model

        class Machine

        class Case {
            contains system: Machine
            contains spare: Machine
        }

        global containment shared: Machine
    """.trimIndent()

    private val nameMap = """
        {
            "entries": [
                {
                    "sysml": "Case::system",
                    "oxsts": "Case.system"
                }
            ]
        }
    """.trimIndent()

    @Test
    fun `a declaration the name map traces is shown on its SysML element`() {
        val relocated = relocate(nameMap, featureNamed("system"))

        assertThat(relocated.violations.single().locationText).isEqualTo("model.sysml: Case::system")
    }

    @Test
    fun `a declaration without an entry keeps its location`() {
        val relocated = relocate(nameMap, featureNamed("spare"))

        assertThat(relocated.violations.single().locationText).startsWith("model.semantifyr:")
    }

    @Test
    fun `a declaration outside a class keeps its location`() {
        val relocated = relocate(nameMap, featureNamed("shared"))

        assertThat(relocated.violations.single().locationText).startsWith("model.semantifyr:")
    }

    @Test
    fun `without a name map every location is kept`() {
        val relocated = relocate(null, featureNamed("system"))

        assertThat(relocated.violations.single().locationText).startsWith("model.semantifyr:")
    }

    private fun relocate(
        nameMapText: String?,
        location: FeatureDeclaration,
    ): PatternViolationException {
        val nameMapPath = temporaryDirectory.resolve("model.names.json")
        if (nameMapText != null) {
            nameMapPath.writeText(nameMapText)
        }
        val violation = PatternViolation(location, location, PatternMatch(emptyList()), "broken")
        return SysMLElementLocations(Path.of("model.sysml"), nameMapPath).relocate(PatternViolationException(listOf(violation)))
    }

    private fun featureNamed(name: String): FeatureDeclaration {
        val modelPath = temporaryDirectory.resolve("model.semantifyr")
        modelPath.writeText(model)
        val context = injector.getInstance(SemantifyrLoader::class.java).startContext()
            .loadModelPaths(listOf(modelPath))
            .buildAndResolve()
        return context.modelResources.flatMap {
            EcoreUtil2.eAllOfType(it.contents.single(), FeatureDeclaration::class.java)
        }.single {
            it.name == name
        }
    }

}
