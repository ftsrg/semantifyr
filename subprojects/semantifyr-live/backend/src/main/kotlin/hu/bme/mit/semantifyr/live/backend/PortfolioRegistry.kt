/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.backends.spin.verification.SpinConfig
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalConfig
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.live.backend.data.BackendResponse
import hu.bme.mit.semantifyr.live.backend.data.PortfolioResponse
import hu.bme.mit.semantifyr.portfolios.Backends
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio

object PortfolioRegistry {

    val portfolios: List<VerificationPortfolio> = listOf(
        Portfolios.SmartFull,
        Portfolios.AllAgree,
        Portfolios.ThetaFull,
        SingleBackendPortfolio(Backends.Nuxmv.backend, NuxmvConfig.Ic3Invar),
        SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.SafeDfs),
        SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.Default),
    )

    fun snapshot(environment: ExecutionEnvironment = ExecutionEnvironment.Empty): List<PortfolioResponse> {
        return portfolios.map {
            val backends = Backends.of(it)
            PortfolioResponse(
                id = it.id,
                displayName = backends.singleOrNull()?.displayName ?: it.displayName,
                description = it.description,
                available = it.availability(environment) is AvailabilityReport.Available,
                combined = backends.size > 1,
                backends = backends.map { backend ->
                    BackendResponse(
                        id = backend.id,
                        displayName = backend.displayName,
                    )
                },
            )
        }
    }
}
