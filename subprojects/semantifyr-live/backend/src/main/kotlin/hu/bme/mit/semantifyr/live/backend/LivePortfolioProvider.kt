/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import com.google.inject.Singleton
import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.backends.spin.verification.SpinConfig
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalConfig
import hu.bme.mit.semantifyr.portfolios.Backends
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio

@Singleton
class LivePortfolioProvider : PortfolioProvider {
    override val portfolios = listOf(
        Portfolios.SmartFull,
        Portfolios.AllAgree,
        Portfolios.ThetaFull,
        SingleBackendPortfolio(Backends.Nuxmv.backend, NuxmvConfig.Ic3Invar),
        SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.SafeDfs),
        SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.Default),
    )

    override val defaultPortfolio = Portfolios.Default
}
