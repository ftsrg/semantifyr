/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.cli

import com.github.ajalt.clikt.core.Context
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.options.CoverageOptionGroup
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory

class GammaVerifyCommand(
    gammaInjector: Injector,
    oxstsInjector: Injector,
    verifierFactory: SemantifyrVerifierFactory,
    portfolioProvider: PortfolioProvider,
) : GammaCasesCommand("verify", CoverageOptionGroup(), gammaInjector, oxstsInjector, verifierFactory, portfolioProvider) {
    override fun help(context: Context): String {
        return "Verify the cases of a Gamma model."
    }
}
