/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.github.ajalt.clikt.testing.test
import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.backends.spin.verification.SpinConfig
import hu.bme.mit.semantifyr.backends.theta.executor.DockerBasedThetaXstsExecutor
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalConfig
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.portfolios.Backends
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.portfolio.ConcurrencyGate
import hu.bme.mit.semantifyr.verifier.portfolio.PortfolioLeg
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PortfoliosCommandTest {

    private class StatedPortfolio(
        override val id: String,
        private val stated: AvailabilityReport,
        override val legs: List<PortfolioLeg<*>>,
    ) : VerificationPortfolio() {
        override val displayName = "Stated $id"
        override val description = "The $id portfolio of the test."

        var probedIn: ExecutionEnvironment? = null

        override fun availability(environment: ExecutionEnvironment): AvailabilityReport {
            probedIn = environment
            return stated
        }

        override suspend fun verify(
            parentInjector: Injector,
            request: BackendVerificationRequest,
            gate: ConcurrencyGate,
            environment: ExecutionEnvironment,
            progress: ProgressContext,
            readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
        ): BackendVerificationResult {
            error("the portfolios command verifies nothing")
        }
    }

    private class StatedPortfolioProvider(
        override val portfolios: List<VerificationPortfolio>,
    ) : PortfolioProvider {
        override val defaultPortfolio = portfolios.first()
    }

    @Test
    suspend fun `every portfolio is listed with whether it can run, and each leg with its backend, configuration and soundness`() {
        val racing = StatedPortfolio(
            id = "racing",
            stated = AvailabilityReport.Available,
            legs = listOf(
                PortfolioLeg(Backends.Nuxmv.backend, NuxmvConfig.Ic3Invar),
                PortfolioLeg(Backends.Spin.backend, SpinConfig.SafeDfs),
                PortfolioLeg(Backends.Uppaal.backend, UppaalConfig.OverApproximation),
            ),
        )
        val absent = StatedPortfolio(
            id = "absent",
            stated = AvailabilityReport.Unavailable(
                "no backend is installed",
                listOf(
                    "Install Spin.",
                    "Install nuXmv.",
                ),
            ),
            legs = listOf(
                PortfolioLeg(Backends.Spin.backend, SpinConfig.SafeDfs),
            ),
        )
        val provider = StatedPortfolioProvider(
            listOf(
                racing,
                absent,
            ),
        )
        val command = PortfoliosCommand(provider)

        val result = command.test(emptyList<String>()) {
            command.execute(it)
        }

        assertThat(result.statusCode).describedAs(result.output).isZero()
        assertThat(result.stdout.trimEnd().lines()).containsExactly(
            "racing  Stated racing  available",
            "    The racing portfolio of the test.",
            "    ${Backends.Nuxmv.backend.displayName} ${NuxmvConfig.Ic3Invar.id}, exact",
            "    ${Backends.Spin.backend.displayName} ${SpinConfig.SafeDfs.id}, under-approximating",
            "    ${Backends.Uppaal.backend.displayName} ${UppaalConfig.OverApproximation.id}, over-approximating",
            "absent  Stated absent  unavailable: no backend is installed",
            "    The absent portfolio of the test.",
            "    ${Backends.Spin.backend.displayName} ${SpinConfig.SafeDfs.id}, under-approximating",
            "    hint: Install Spin.",
            "    hint: Install nuXmv.",
        )
    }

    @Test
    suspend fun `each portfolio is probed in the environment the Theta options choose`() {
        val portfolio = StatedPortfolio("probed", AvailabilityReport.Available, emptyList())
        val command = PortfoliosCommand(StatedPortfolioProvider(listOf(portfolio)))

        val result = command.test(
            listOf(
                "--theta-executor",
                "docker",
            ),
        ) {
            command.execute(it)
        }

        assertThat(result.statusCode).describedAs(result.output).isZero()
        assertThat(portfolio.probedIn?.get(ThetaExecutorKey)).isInstanceOf(DockerBasedThetaXstsExecutor::class.java)
    }
}
