/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.frontends.sysml.testing.CorpusEntry
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLCorpus
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Portfolios
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.io.path.Path

// the launcher offers no library variant, so these models are not in the frontend tests
class SysMLConformanceTests {
    companion object {
        private val helper = SysMLv2FrontendTestHelper()
        private val artifactRoot = SysMLv2FrontendTestHelper.testArtifactRoot(SysMLConformanceTests::class.java)
        private val fixture = Path("src", "semanticTest", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLConformanceTests")

        private fun entriesOf(file: String): List<CorpusEntry> {
            return SysMLCorpus.entries(fixture).filter {
                it.model.file == file
            }
        }

        @JvmStatic
        fun `Fifo Queue Cases Reach Their Expected Verdict`(): List<CorpusEntry> {
            return entriesOf("fifoqueue.sysml")
        }

        @JvmStatic
        fun `Top Down Transition Cases Reach Their Expected Verdict`(): List<CorpusEntry> {
            return entriesOf("topdowntransition.sysml")
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    suspend fun `Fifo Queue Cases Reach Their Expected Verdict`(entry: CorpusEntry) {
        check(entry, SysMLv2Variant.Fifo)
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    suspend fun `Top Down Transition Cases Reach Their Expected Verdict`(entry: CorpusEntry) {
        check(entry, SysMLv2Variant.TopDown)
    }

    private suspend fun check(entry: CorpusEntry, variant: SysMLv2Variant) {
        val frontend = helper.buildFrontend(entry.modelPath, Portfolios.SmartFull, artifactRoot.resolve(variant.name.lowercase()), variant)
        helper.checkConformance(frontend, entry)
    }
}
