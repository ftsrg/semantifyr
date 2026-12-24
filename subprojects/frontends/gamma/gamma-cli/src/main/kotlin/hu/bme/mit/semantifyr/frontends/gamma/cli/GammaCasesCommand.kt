/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.cli

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.options.ArtifactOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.BackendOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.CaseRunOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.CompilationOptionGroup
import hu.bme.mit.semantifyr.cli.common.verifyCase
import hu.bme.mit.semantifyr.cli.common.verifyOutputOption
import hu.bme.mit.semantifyr.frontends.gamma.GammaFrontend
import hu.bme.mit.semantifyr.frontends.gamma.GammaVerificationCase
import hu.bme.mit.semantifyr.frontends.gamma.discovery.GammaVerificationCaseDiscoverer
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory

abstract class GammaCasesCommand(
    private val name: String,
    caseRun: CaseRunOptionGroup,
    private val gammaInjector: Injector,
    private val oxstsInjector: Injector,
    private val verifierFactory: SemantifyrVerifierFactory,
    portfolioProvider: PortfolioProvider,
) : SuspendingCliktCommand(name) {
    private val logger by loggerFactory()

    override val printHelpOnEmptyArgs = true

    private val model by gammaModelArgument()

    private val caseNames by option("--case-name")
        .multiple()
        .help("Qualified name of a case, repeatable.")

    private val workspace by option("--workspace")
        .path(mustExist = true, canBeFile = false)
        .help("The directory whose Gamma files, in it and below it, the model's imports resolve in; by default the Gamma files of the model's own directory, and none below it.")

    private val backendOptions by BackendOptionGroup(portfolioProvider)
    private val compilationOptions by CompilationOptionGroup()
    private val artifactOptions by ArtifactOptionGroup()
    private val caseRunOptions by caseRun
    private val output by verifyOutputOption()

    override suspend fun run() {
        val portfolio = backendOptions.portfolio
        logger.info {
            "$name model=${model.path} portfolio=${portfolio.id} environment=${backendOptions.resolved} timeout=${backendOptions.timeout}"
        }

        model.check()
        caseRunOptions.check()
        artifactOptions.checkOutputDirectory()
        backendOptions.checkAvailable()

        val gammaModel = model.read(gammaInjector, workspace)
        val cases = selectCases(gammaInjector.getInstance(GammaVerificationCaseDiscoverer::class.java).discover(gammaModel))

        val frontend = GammaFrontend.Builder()
            .gammaInjector(gammaInjector)
            .oxstsInjector(oxstsInjector)
            .verifierFactory(caseRunOptions.verifierFactoryOver(oxstsInjector, verifierFactory))
            .portfolio(portfolio)
            .environment(backendOptions.resolved)
            .timeout(backendOptions.timeout)
            .artifacts(artifactOptions.resolved)
            .outputDirectory(artifactOptions.resolvedOutputDirectory)
            .optimization(compilationOptions.resolved)
            .build()

        val exitCode = ExitCode.worst(
            cases.map { case ->
                val caseExitCode = verifyCase(output, case.qualifiedName, caseRunOptions::remarkOn) {
                    frontend.verify(case).outcome
                }
                caseRunOptions.exitCodeOf(caseExitCode)
            },
        )
        if (exitCode != ExitCode.Success) {
            throw CommandExit(exitCode)
        }
    }

    private fun selectCases(cases: List<GammaVerificationCase>): List<GammaVerificationCase> {
        if (caseNames.isNotEmpty()) {
            return caseNames.map { name ->
                cases.firstOrNull {
                    it.qualifiedName == name
                } ?: throw CommandExit(ExitCode.Input, "No verification case is named '$name'.")
            }
        }
        if (cases.isEmpty()) {
            throw CommandExit(ExitCode.Input, "No verification case matches the selection.")
        }
        return cases
    }
}
