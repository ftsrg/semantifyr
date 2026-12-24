/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.discovery.ManifestVerdict
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

class SysMLCorpusTest {

    companion object {
        private val helper = SysMLv2FrontendTestHelper()
        private val artifactRoot = SysMLv2FrontendTestHelper.testArtifactRoot(SysMLCorpusTest::class.java)
    }

    private fun declaredCases(model: Path): List<String> {
        return helper.buildFrontend(model, Portfolios.SmartFull, artifactRoot).verificationCases().map {
            it.qualifiedName.substringAfterLast("::")
        }
    }

    @ParameterizedTest
    @MethodSource("hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper#manifestDirectories")
    fun `the manifest lists every model file that declares cases`(directory: Path) {
        val modelFiles = directory.listDirectoryEntries().filter {
            it.extension == "sysml" && declaredCases(it).isNotEmpty()
        }.map {
            it.name
        }

        assertThat(
            CaseManifest.load(directory).models.map {
                it.file
            },
        ).containsExactlyInAnyOrderElementsOf(modelFiles)
    }

    @ParameterizedTest
    @MethodSource("hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper#manifestDirectories")
    fun `the manifest lists exactly the cases its model files declare`(directory: Path) {
        CaseManifest.load(directory).models.forEach { model ->
            assertThat(
                model.cases.map {
                    it.name
                },
            ).describedAs(model.file).containsExactlyElementsOf(declaredCases(directory.resolve(model.file)))
        }
    }

    @Test
    fun `only nightly cases may lack a known verdict`() {
        assertThat(
            SysMLv2FrontendTestHelper.corpusEntries.filter {
                it.case.verdict == ManifestVerdict.Unknown
            },
        ).isEmpty()
    }
}
