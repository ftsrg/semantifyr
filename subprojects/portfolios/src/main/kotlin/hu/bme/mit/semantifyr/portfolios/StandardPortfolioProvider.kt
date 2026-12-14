/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import com.google.inject.Singleton
import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.backends.spin.verification.SpinConfig
import hu.bme.mit.semantifyr.backends.theta.ThetaConfig
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalConfig
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio

@Singleton
class StandardPortfolioProvider : PortfolioProvider {
    override val portfolios = listOf(
        Portfolios.SmartFull,
        Portfolios.AllAgree,
        Portfolios.ThetaFull,
    ) + ThetaConfig.entries.map {
        SingleBackendPortfolio(Backends.Theta.backend, it, Backends.Theta.displayName)
    } + UppaalConfig.entries.map {
        SingleBackendPortfolio(Backends.Uppaal.backend, it, Backends.Uppaal.displayName)
    } + NuxmvConfig.entries.map {
        SingleBackendPortfolio(Backends.Nuxmv.backend, it, Backends.Nuxmv.displayName)
    } + SpinConfig.entries.map {
        SingleBackendPortfolio(Backends.Spin.backend, it, Backends.Spin.displayName)
    }

    override val defaultPortfolio = Portfolios.Default
}
