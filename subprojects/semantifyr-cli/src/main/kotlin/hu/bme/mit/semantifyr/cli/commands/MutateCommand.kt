/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import com.github.ajalt.clikt.core.Context
import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.options.MutationOptionGroup
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.eclipse.xtext.resource.FileExtensionProvider

class MutateCommand @Inject constructor(
    semantifyrLoader: SemantifyrLoader,
    fileExtensionProvider: FileExtensionProvider,
    verificationCaseDiscoverer: VerificationCaseDiscoverer,
    injector: Injector,
    verifierFactory: SemantifyrVerifierFactory,
    portfolioProvider: PortfolioProvider,
) : CasesCommand("mutate", MutationOptionGroup(), semantifyrLoader, fileExtensionProvider, verificationCaseDiscoverer, injector, verifierFactory, portfolioProvider) {
    override fun help(context: Context): String {
        return "Change the semantic library in one place at a time, and find the changes that no case of a Semantifyr model notices."
    }
}
