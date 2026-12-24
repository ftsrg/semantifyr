/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.options.ArtifactOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.BackendOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.CaseRunOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.CompilationOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.VerificationCaseSpecificationOptionGroup
import hu.bme.mit.semantifyr.cli.common.verifyCase
import hu.bme.mit.semantifyr.cli.common.verifyOutputOption
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.eclipse.xtext.resource.FileExtensionProvider
import kotlin.time.toJavaDuration

abstract class CasesCommand(
    private val name: String,
    caseRun: CaseRunOptionGroup,
    semantifyrLoader: SemantifyrLoader,
    fileExtensionProvider: FileExtensionProvider,
    verificationCaseDiscoverer: VerificationCaseDiscoverer,
    private val injector: Injector,
    private val verifierFactory: SemantifyrVerifierFactory,
    portfolioProvider: PortfolioProvider,
) : BaseSemantifyrCommand(name, semantifyrLoader, fileExtensionProvider) {
    private val logger by loggerFactory()

    private val caseSpecificationOptions by VerificationCaseSpecificationOptionGroup(verificationCaseDiscoverer)
    private val tagOptions by TagOptionGroup()
    private val backendOptions by BackendOptionGroup(portfolioProvider)
    private val compilationOptions by CompilationOptionGroup()
    private val artifactOptions by ArtifactOptionGroup()
    private val caseRunOptions by caseRun
    private val output by verifyOutputOption()

    override suspend fun run() {
        val portfolio = backendOptions.portfolio
        logger.info {
            "$name model=$model libraries=$libraries portfolio=${portfolio.id} environment=${backendOptions.resolved} timeout=${backendOptions.timeout}"
        }

        checkInputs()
        caseRunOptions.check()
        artifactOptions.checkOutputDirectory()
        backendOptions.checkAvailable()

        val semantifyrModelContext = readModelContext()
        val cases = caseSpecificationOptions.collectVerificationCases(semantifyrModelContext, tagOptions.filter)

        val verifier = caseRunOptions.verifierFactoryOver(injector, verifierFactory).create(
            portfolio,
            backendOptions.resolved,
            backendOptions.timeout.toJavaDuration(),
            artifactOptions.resolved,
            artifactOptions.resolvedOutputDirectory,
            compilationOptions.resolved,
        )

        val exitCode = ExitCode.worst(
            cases.map { case ->
                val caseExitCode = verifyCase(output, case.qualifiedName, caseRunOptions::remarkOn) {
                    verifier.verify(case)
                }
                caseRunOptions.exitCodeOf(caseExitCode)
            },
        )
        if (exitCode != ExitCode.Success) {
            throw CommandExit(exitCode)
        }
    }
}
