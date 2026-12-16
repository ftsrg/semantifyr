/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.google.inject.Inject
import hu.bme.mit.semantifyr.backend.SoundnessDirection
import hu.bme.mit.semantifyr.cli.common.options.ThetaOptionGroup
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.portfolios.PortfoliosResponse

class PortfoliosCommand @Inject constructor(
    private val portfolioProvider: PortfolioProvider,
) : SuspendingCliktCommand("portfolios") {
    private val logger by loggerFactory()

    private val thetaOptions by ThetaOptionGroup()

    override fun help(context: Context): String {
        return "List the portfolios, the strategies for the backend runs, and whether each can run on this machine."
    }

    override suspend fun run() {
        logger.debug { "portfolios: enumerating ${portfolioProvider.portfolios.size} portfolios and probing each" }
        val response = PortfoliosResponse.of(portfolioProvider.portfolios, portfolioProvider.defaultPortfolio, thetaOptions.resolved)
        for (portfolio in response.portfolios) {
            val unavailable = portfolio.unavailable
            val state = if (unavailable == null) "available" else "unavailable: ${unavailable.reason}"
            echo("${portfolio.id}  ${portfolio.displayName}  $state")
            echo("    ${portfolio.description}")
            for (leg in portfolio.legs) {
                echo("    ${leg.backend.displayName} ${leg.configuration}, ${soundnessWords(leg.soundness)}")
            }
            for (hint in unavailable?.hints.orEmpty()) {
                echo("    hint: $hint")
            }
        }
    }

    private fun soundnessWords(soundness: SoundnessDirection): String {
        return when (soundness) {
            SoundnessDirection.Exact -> "exact"
            SoundnessDirection.OverApproximating -> "over-approximating"
            SoundnessDirection.UnderApproximating -> "under-approximating"
        }
    }
}
