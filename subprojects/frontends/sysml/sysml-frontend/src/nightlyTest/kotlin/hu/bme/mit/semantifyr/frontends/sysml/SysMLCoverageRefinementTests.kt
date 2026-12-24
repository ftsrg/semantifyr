/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.readCoverageFile
import hu.bme.mit.semantifyr.coverage.recording.CoverageConfiguration
import hu.bme.mit.semantifyr.coverage.refinementViolations
import hu.bme.mit.semantifyr.frontends.sysml.testing.CorpusEntry
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLCorpus
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.assumePortfolioAvailable
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import kotlin.io.path.Path

class SysMLCoverageRefinementTests {
    companion object {
        private val corpus = Path("..", "models", "semantics")
        private val frontend by lazy {
            SysMLv2FrontendTestHelper().buildFrontend(
                corpus.resolve("semanticstest.sysml"),
                Portfolios.SmartFull,
                SysMLv2FrontendTestHelper.testArtifactRoot(SysMLCoverageRefinementTests::class.java),
                coverage = CoverageConfiguration(CoverageTime.VerificationTime),
            )
        }

        @JvmStatic
        fun `What A Case Runs Was Compiled And What Was Compiled Is Reachable`(): List<CorpusEntry> {
            return SysMLCorpus.entries(corpus)
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    suspend fun `What A Case Runs Was Compiled And What Was Compiled Is Reachable`(entry: CorpusEntry) {
        assumePortfolioAvailable(Portfolios.SmartFull)
        val case = frontend.verificationCases().single {
            it.qualifiedName.substringAfterLast("::") == entry.case.name
        }

        val outcome = frontend.verify(case).outcome

        assertThat(outcome.report.result.verdict).isEqualTo(entry.case.expectedVerdict)
        val coverage = readCoverageFile(outcome.reportPath.resolveSibling(COVERAGE_FILE_NAME))
        assertThat(coverage.case.covered.keys).containsExactlyElementsOf(CoverageTime.entries)
        assertThat(refinementViolations(coverage)).isEmpty()
    }
}
