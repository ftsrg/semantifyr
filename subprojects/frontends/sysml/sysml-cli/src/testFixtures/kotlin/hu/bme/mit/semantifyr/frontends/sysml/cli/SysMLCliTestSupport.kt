/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import com.github.ajalt.clikt.testing.CliktCommandTestResult
import com.github.ajalt.clikt.testing.test
import com.google.inject.AbstractModule
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.cli.common.FakePortfolioVerifierFactory
import hu.bme.mit.semantifyr.cli.common.execute
import hu.bme.mit.semantifyr.cli.common.fakePortfolio
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import org.eclipse.xtext.resource.FileExtensionProvider
import kotlin.io.path.Path

val smokeModel = Path("../models/smoke/smoke.sysml")

val oxstsInjector by lazy {
    OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
}

val oxstsExtensions by lazy {
    oxstsInjector.getInstance(FileExtensionProvider::class.java).fileExtensions
}

suspend fun runSysMLCli(
    vararg arguments: String,
    portfolio: VerificationPortfolio = fakePortfolio("fixed", VerificationVerdict.Passed),
): CliktCommandTestResult {
    val child = oxstsInjector.createChildInjector(
        object : AbstractModule() {
            override fun configure() {
                bind(SemantifyrVerifierFactory::class.java).toInstance(FakePortfolioVerifierFactory(oxstsInjector, portfolio))
            }
        },
    )
    val command = child.getInstance(SemantifyrSysMLCommand::class.java)
    return command.test(arguments.toList()) {
        command.execute(it)
    }
}
