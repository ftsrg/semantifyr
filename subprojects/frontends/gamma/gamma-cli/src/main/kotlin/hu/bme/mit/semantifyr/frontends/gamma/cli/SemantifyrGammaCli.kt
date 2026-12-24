/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.cli

import com.github.ajalt.clikt.parsers.CommandLineParser
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.PortfoliosCommand
import hu.bme.mit.semantifyr.cli.common.RootCommand
import hu.bme.mit.semantifyr.cli.common.execute
import hu.bme.mit.semantifyr.frontends.gamma.lang.GammaStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.portfolios.StandardPortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory

class SemantifyrGammaCommand(
    gammaInjector: Injector,
    oxstsInjector: Injector,
    verifierFactory: SemantifyrVerifierFactory,
    portfolioProvider: PortfolioProvider,
) : RootCommand(
    "semantifyr-gamma",
    "Verify Gamma models with Semantifyr, a framework to support the declarative definition of engineering model semantics.",
    listOf(
        GammaVerifyCommand(gammaInjector, oxstsInjector, verifierFactory, portfolioProvider),
        GammaCompileCommand(gammaInjector, oxstsInjector),
        GammaMutateCommand(gammaInjector, oxstsInjector, verifierFactory, portfolioProvider),
        PortfoliosCommand(portfolioProvider),
    ),
)

suspend fun main(arguments: Array<String>) {
    val gammaInjector = GammaStandaloneSetup().createInjectorAndDoEMFRegistration()
    val oxstsInjector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    val command = SemantifyrGammaCommand(gammaInjector, oxstsInjector, oxstsInjector.getInstance(SemantifyrVerifierFactory::class.java), StandardPortfolioProvider())
    CommandLineParser.main(command) {
        command.execute(arguments.asList())
    }
}
