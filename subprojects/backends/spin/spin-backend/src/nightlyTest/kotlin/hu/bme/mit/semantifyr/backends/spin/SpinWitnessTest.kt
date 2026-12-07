/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin

import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutorKey
import hu.bme.mit.semantifyr.backends.spin.verification.SpinBackend
import hu.bme.mit.semantifyr.backends.spin.verification.SpinConfig
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.BackendVerdictPortfolio
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.assumeBackendAvailable
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.io.path.Path

class SpinWitnessTest {

    companion object {

        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val helper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)
        private val portfolio = BackendVerdictPortfolio(SpinBackend(), SpinConfig.SafeDfs)

        private val context by lazy {
            helper.semantifyrLoader
                .startContext()
                .loadModels(Path("../../../../oxsts-test-models/semantic"))
                .buildAndResolve()
        }

        @JvmStatic
        @BeforeAll
        fun assumeSpinAvailable() {
            assumeBackendAvailable(SpinExecutorKey)
        }

        @JvmStatic
        fun `Witnesses Re-verify Through All Backends`(): List<Arguments> {
            return helper.collectAcceptedCasesAsArguments(
                context,
                portfolio,
                SemantifyrVerifierTestHelper.testArtifactRoot(SpinWitnessTest::class.java).resolve("capability-check"),
                helper.casesExpectingWitness,
            )
        }
    }

    @ParameterizedTest
    @MethodSource
    suspend fun `Witnesses Re-verify Through All Backends`(verificationCase: VerificationCase) {
        helper.checkTestModel(
            context,
            verificationCase,
            verificationPortfolio = portfolio,
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(SpinWitnessTest::class.java),
            validationPortfolio = Portfolios.AllAgree,
        )
    }
}
