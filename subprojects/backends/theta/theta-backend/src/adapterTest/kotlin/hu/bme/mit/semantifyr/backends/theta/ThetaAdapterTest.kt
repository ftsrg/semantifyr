/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.ReportPropertyValue
import hu.bme.mit.semantifyr.verifier.ReportValue
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.assumeBackendAvailable
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class ThetaAdapterTest {

    companion object {

        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val helper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)

        @JvmStatic
        @BeforeAll
        fun assumeThetaAvailable() {
            assumeBackendAvailable(ThetaExecutorKey)
        }
    }

    @Test
    suspend fun `smoke case verifies and its witness re-verifies`() {
        val context = helper.semantifyrLoader
            .startContext()
            .loadModels(Path("../../../../oxsts-test-models/smoke"))
            .buildAndResolve()

        val case = helper.collectVerificationCases(context).single()
        helper.checkVerificationCase(
            context = context,
            case = case,
            verificationPortfolio = SingleBackendPortfolio(ThetaBackend(), ThetaConfig.CegarExplPredCombined),
            validationPortfolio = SingleBackendPortfolio(ThetaBackend(), ThetaConfig.CegarExplPredCombined),
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(ThetaAdapterTest::class.java),
            expectedVerdict = helper.expectedVerdictFromTags(case),
        )
    }

    @Test
    suspend fun `an observed value is reported in every state and a compile-time one once`() {
        val context = helper.semantifyrLoader
            .startContext()
            .loadModels(Path("src/adapterTest/resources/observed_lamp.semantifyr"))
            .buildAndResolve()

        val report = helper.runVerificationCase(
            context = context,
            case = helper.collectVerificationCases(context).single(),
            verificationPortfolio = SingleBackendPortfolio(ThetaBackend(), ThetaConfig.CegarExplPredCombined),
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(ThetaAdapterTest::class.java),
        ).report

        assertThat(report.result.verdict).isEqualTo(VerificationVerdict.Passed)
        val trace = requireNotNull(report.trace)
        val lamp = "semantifyr::verification::observed_lamp::Lamp"
        assertThat(
            trace.states.map {
                it.properties
            },
        ).containsExactly(
            listOf(ReportPropertyValue("root.lamp", "$lamp::lit", ReportValue.Bool(false))),
            listOf(ReportPropertyValue("root.lamp", "$lamp::lit", ReportValue.Bool(true))),
        )
        assertThat(trace.constants).containsExactly(ReportPropertyValue("root.lamp", "$lamp::wattage", ReportValue.Integer(60)))
        assertThat(trace.absent).isEmpty()
    }
}
