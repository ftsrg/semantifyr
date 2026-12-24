/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import com.github.ajalt.clikt.core.Context
import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.options.MutationOptionGroup
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.eclipse.xtext.resource.FileExtensionProvider

class SysMLMutateCommand @Inject constructor(
    verificationCaseDiscoverer: VerificationCaseDiscoverer,
    injector: Injector,
    fileExtensionProvider: FileExtensionProvider,
    compiler: SysMLv2Compiler,
    verifierFactory: SemantifyrVerifierFactory,
    portfolioProvider: PortfolioProvider,
) : SysMLCasesCommand("mutate", MutationOptionGroup(), verificationCaseDiscoverer, injector, fileExtensionProvider, compiler, verifierFactory, portfolioProvider) {
    override fun help(context: Context): String {
        return "Change the semantic library in one place at a time, and find the changes that no case of a SysML v2 model notices."
    }
}
