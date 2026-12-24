/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.assumeBackendAvailable
import hu.bme.mit.semantifyr.verifier.assumePortfolioAvailable
import hu.bme.mit.semantifyr.verifier.discovery.CaseFilter
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.DynamicTest
import org.junit.jupiter.api.Named
import org.junit.jupiter.api.TestFactory
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.io.path.Path
import kotlin.time.Duration.Companion.minutes

class ThetaSemanticConformanceTest {

    companion object {

        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val helper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)
        private val portfolio = SingleBackendPortfolio(ThetaBackend(), ThetaConfig.CegarExplPredCombined)

        private val context by lazy {
            helper.semantifyrLoader.startContext()
                .loadModels(Path("../../../../oxsts-test-models/semantic"))
                .buildAndResolve()
        }

        @JvmStatic
        @BeforeAll
        fun assumeThetaAvailable() {
            assumeBackendAvailable(ThetaExecutorKey)
        }

        @JvmStatic
        fun `OXSTS Semantic Test Suite Passes`(): List<Arguments> {
            return helper.collectAcceptedCasesAsArguments(
                context,
                portfolio,
                SemantifyrVerifierTestHelper.testArtifactRoot(ThetaSemanticConformanceTest::class.java).resolve("capability-check"),
            )
        }

        @JvmStatic
        fun `a whole-delay proof of a model whose clock tests are not all closed is Inconclusive`(): List<Named<VerificationCase>> {
            val proofs = CaseFilter.Matching {
                !helper.casesExpectingWitness.matches(it)
            }
            return approximatedCases(proofs)
        }

        private val approximatedTraceCases by lazy {
            approximatedCases(helper.casesExpectingWitness)
        }

        private fun approximatedCases(filter: CaseFilter): List<Named<VerificationCase>> {
            return helper.collectApproximatedCasesAsArguments(
                context,
                portfolio,
                SemantifyrVerifierTestHelper.testArtifactRoot(ThetaSemanticConformanceTest::class.java).resolve("lowering-check"),
                filter,
            )
        }
    }

    @ParameterizedTest
    @MethodSource
    suspend fun `OXSTS Semantic Test Suite Passes`(verificationCase: VerificationCase) {
        helper.checkTestModel(
            context,
            verificationCase,
            verificationPortfolio = portfolio,
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(ThetaSemanticConformanceTest::class.java),
        )
    }

    @ParameterizedTest
    @MethodSource
    suspend fun `a whole-delay proof of a model whose clock tests are not all closed is Inconclusive`(verificationCase: VerificationCase) {
        helper.checkTestModel(
            context,
            verificationCase,
            verificationPortfolio = portfolio,
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(ThetaSemanticConformanceTest::class.java),
            expectedVerdict = VerificationVerdict.Inconclusive,
        )
    }

    @TestFactory
    fun `a whole-delay trace of a model whose clock tests are not all closed is the tagged verdict or Inconclusive`(): List<DynamicTest> {
        val cases = approximatedTraceCases.map {
            it.payload
        }
        assertThat(cases).isNotEmpty()
        val tracesFound = mutableListOf<Boolean>()
        val traces = cases.map { verificationCase ->
            DynamicTest.dynamicTest(verificationCase.qualifiedName) {
                assumePortfolioAvailable(portfolio)
                val outcome = helper.runVerificationCaseBlocking(
                    context,
                    verificationCase,
                    portfolio,
                    SemantifyrVerifierTestHelper.testArtifactRoot(ThetaSemanticConformanceTest::class.java),
                    timeout = 1.minutes,
                )
                val result = outcome.report.result
                assertThat(result.verdict)
                    .describedAs("${verificationCase.qualifiedName} (${result.message ?: "no message"})")
                    .isIn(helper.expectedVerdictFromTags(verificationCase), VerificationVerdict.Inconclusive)
                tracesFound += result.verdict == helper.expectedVerdictFromTags(verificationCase)
            }
        }
        val someFound = DynamicTest.dynamicTest("the whole-delay lowering finds a trace of some model whose clock tests are not all closed") {
            assumeTrue(tracesFound.isNotEmpty() && tracesFound.size == cases.size)
            assertThat(tracesFound).contains(true)
        }
        return traces + someFound
    }
}
