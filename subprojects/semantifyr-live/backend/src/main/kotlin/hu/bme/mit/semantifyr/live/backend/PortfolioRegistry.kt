/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import com.google.inject.Inject
import com.google.inject.Singleton
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.portfolios.PortfoliosResponse

@Singleton
class PortfolioRegistry @Inject constructor(
    private val portfolioProvider: PortfolioProvider,
    private val serverSettings: ServerSettings,
) {

    private val portfolios = ids.map {
        portfolioProvider.byIdOrNull(it) ?: error("The portfolio provider has no portfolio '$it'")
    }

    fun describe(): PortfoliosResponse {
        return PortfoliosResponse.of(portfolios, portfolioProvider.defaultPortfolio, serverSettings.resolveExecutionEnvironment())
    }

    companion object {
        private val ids = listOf(
            "smart",
            "all-agree",
            "theta",
            "nuxmv-ic3-invar",
            "spin-safe-dfs",
            "uppaal-default",
        )
    }
}
