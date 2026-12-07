/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma

import hu.bme.mit.semantifyr.frontends.gamma.testing.GammaFrontendTestHelper
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.extension
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.name
import kotlin.io.path.walk

class GammaManifestTest {

    companion object {
        private val helper = GammaFrontendTestHelper()

        @JvmStatic
        fun manifestDirectories(): List<Path> {
            return Path("..", "models").walk().filter {
                it.name == "manifest.json"
            }.map {
                it.parent
            }.sorted().toList()
        }
    }

    private fun declaredCases(directory: Path, file: String): List<String> {
        return helper.discoverInWorkspace(directory, file).map {
            it.declaration.name
        }
    }

    @ParameterizedTest
    @MethodSource("manifestDirectories")
    fun `the manifest lists every model file that declares cases`(directory: Path) {
        val modelFiles = directory.walk().filter {
            it.extension == "gamma"
        }.map {
            directory.relativize(it).invariantSeparatorsPathString
        }.filter {
            declaredCases(directory, it).isNotEmpty()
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
            ).describedAs(model.file).containsExactlyElementsOf(declaredCases(directory, model.file))
        }
    }
}
