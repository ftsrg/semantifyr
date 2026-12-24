/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.website

import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name
import kotlin.io.path.walk

class ModelManifestsTest {

    companion object {
        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val loader = injector.getInstance(SemantifyrLoader::class.java)
        private val discoverer = injector.getInstance(VerificationCaseDiscoverer::class.java)

        @JvmStatic
        fun manifestDirectories(): List<Path> {
            return Path("models").walk().filter {
                it.name == "manifest.json"
            }.map {
                it.parent
            }.sorted().toList()
        }
    }

    private fun declaredCases(model: Path): List<String> {
        return discoverer.discover(loader.loadStandaloneModel(model)).map {
            it.qualifiedName.substringAfterLast("::")
        }
    }

    @ParameterizedTest
    @MethodSource("manifestDirectories")
    fun `the manifest lists every model file that declares cases`(directory: Path) {
        val modelFiles = directory.walk().filter {
            it.extension == "semantifyr" && declaredCases(it).isNotEmpty()
        }.map {
            directory.relativize(it).invariantSeparatorsPathString
        }.toList()

        assertThat(
            CaseManifest.load(directory).models.map {
                it.file
            },
        ).containsExactlyInAnyOrderElementsOf(modelFiles)
    }

    @ParameterizedTest
    @MethodSource("manifestDirectories")
    fun `the manifest lists exactly the cases its model files declare`(directory: Path) {
        CaseManifest.load(directory).models.forEach { model ->
            assertThat(
                model.cases.map {
                    it.name
                },
            ).describedAs(model.file).containsExactlyElementsOf(declaredCases(directory.resolve(model.file)))
        }
    }
}
