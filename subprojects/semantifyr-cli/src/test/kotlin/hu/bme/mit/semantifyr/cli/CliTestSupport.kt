/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli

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

val testModels = Path("../../oxsts-test-models")
val smokeDirectory = testModels.resolve("smoke")
val smokeModel = smokeDirectory.resolve("smoke.semantifyr")
const val SMOKE_CASE = "semantifyr::verification::smoke::CounterReachesThree"

private val injector by lazy {
    OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
}

val oxstsExtensions by lazy {
    injector.getInstance(FileExtensionProvider::class.java).fileExtensions
}

suspend fun runCli(
    vararg arguments: String,
    portfolio: VerificationPortfolio = fakePortfolio("fixed", VerificationVerdict.Passed),
): CliktCommandTestResult {
    val child = injector.createChildInjector(
        object : AbstractModule() {
            override fun configure() {
                bind(SemantifyrVerifierFactory::class.java).toInstance(FakePortfolioVerifierFactory(injector, portfolio))
            }
        },
    )
    val command = child.getInstance(SemantifyrCommand::class.java)
    return command.test(arguments.toList()) {
        command.execute(it)
    }
}
