/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutorKey
import hu.bme.mit.semantifyr.backends.spin.verification.SpinBackend
import hu.bme.mit.semantifyr.backends.spin.verification.SpinConfig
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.ReportObservation
import hu.bme.mit.semantifyr.verifier.ReportPropertyValue
import hu.bme.mit.semantifyr.verifier.ReportValue
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.assumeBackendAvailable
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class SpinAdapterTest {

    companion object {

        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val helper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)

        @JvmStatic
        @BeforeAll
        fun assumeSpinAvailable() {
            assumeBackendAvailable(SpinExecutorKey)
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
            verificationPortfolio = SingleBackendPortfolio(SpinBackend(), SpinConfig.SafeDfs),
            validationPortfolio = SingleBackendPortfolio(SpinBackend(), SpinConfig.SafeDfs),
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(SpinAdapterTest::class.java),
            expectedVerdict = helper.expectedVerdictFromTags(case),
        )
    }

    @Test
    suspend fun `an observed value Spin cannot hold is absent from the trace and costs no verdict`() {
        val context = helper.semantifyrLoader
            .startContext()
            .loadModels(Path("src/adapterTest/resources/observed_lamp.semantifyr"))
            .buildAndResolve()

        val report = helper.runVerificationCase(
            context = context,
            case = helper.collectVerificationCases(context).single(),
            verificationPortfolio = SingleBackendPortfolio(SpinBackend(), SpinConfig.SafeDfs),
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(SpinAdapterTest::class.java),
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
        assertThat(trace.absent).containsExactly(ReportObservation("root.lamp", "$lamp::heat"))
    }
}
