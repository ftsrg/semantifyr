/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import hu.bme.mit.semantifyr.backend.SoundnessDirection
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import kotlinx.serialization.Serializable

@Serializable
data class BackendInfo(
    val id: String,
    val displayName: String,
)

@Serializable
data class LegInfo(
    val backend: BackendInfo,
    val configuration: String,
    val soundness: SoundnessDirection,
)

@Serializable
data class PortfolioUnavailability(
    val reason: String,
    val hints: List<String>,
)

@Serializable
data class PortfolioInfo(
    val id: String,
    val displayName: String,
    val description: String,
    val combined: Boolean,
    val backends: List<BackendInfo>,
    val legs: List<LegInfo>,
    val unavailable: PortfolioUnavailability?,
)

@Serializable
data class PortfoliosResponse(
    val portfolios: List<PortfolioInfo>,
    val defaultPortfolio: String,
) {
    companion object {
        @JvmStatic
        fun of(
            portfolios: List<VerificationPortfolio>,
            defaultPortfolio: VerificationPortfolio,
            environment: ExecutionEnvironment,
        ): PortfoliosResponse {
            return PortfoliosResponse(
                portfolios = portfolios.map {
                    infoOf(it, environment)
                },
                defaultPortfolio = defaultPortfolio.id,
            )
        }

        private fun infoOf(portfolio: VerificationPortfolio, environment: ExecutionEnvironment): PortfolioInfo {
            val legs = portfolio.legs.map {
                LegInfo(
                    backend = BackendInfo(it.backend.id, it.backend.displayName),
                    configuration = it.config.id,
                    soundness = it.config.soundness,
                )
            }
            val backends = legs.map {
                it.backend
            }.distinct()
            val availability = portfolio.availability(environment)
            return PortfolioInfo(
                id = portfolio.id,
                displayName = portfolio.displayName,
                description = portfolio.description,
                combined = backends.size > 1,
                backends = backends,
                legs = legs,
                unavailable = when (availability) {
                    AvailabilityReport.Available -> null
                    is AvailabilityReport.Unavailable -> PortfolioUnavailability(availability.reason, availability.hints)
                },
            )
        }
    }
}
