/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.checkInputPath
import hu.bme.mit.semantifyr.cli.common.options.ArtifactOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.BackendOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.CompilationOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.CoverageOptionGroup
import hu.bme.mit.semantifyr.cli.common.options.VerificationCaseSpecificationOptionGroup
import hu.bme.mit.semantifyr.cli.common.verifyCase
import hu.bme.mit.semantifyr.cli.common.verifyOutputOption
import hu.bme.mit.semantifyr.frontends.sysml.SysMLv2Frontend
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.eclipse.xtext.resource.FileExtensionProvider

class SysMLVerifyCommand @Inject constructor(
    verificationCaseDiscoverer: VerificationCaseDiscoverer,
    private val injector: Injector,
    private val fileExtensionProvider: FileExtensionProvider,
    private val compiler: SysMLv2Compiler,
    private val verifierFactory: SemantifyrVerifierFactory,
    portfolioProvider: PortfolioProvider,
) : SuspendingCliktCommand("verify") {
    private val logger by loggerFactory()

    override val printHelpOnEmptyArgs = true

    private val model by sysMLModelArgument()

    private val libraries by option("-l", "--library")
        .path()
        .multiple()
        .help("A library in the Semantifyr Language added to the bundled SysML v2 library, repeatable.")

    private val caseSpecificationOptions by VerificationCaseSpecificationOptionGroup(verificationCaseDiscoverer)
    private val backendOptions by BackendOptionGroup(portfolioProvider)
    private val compilationOptions by CompilationOptionGroup()
    private val artifactOptions by ArtifactOptionGroup()
    private val coverageOptions by CoverageOptionGroup()
    private val output by verifyOutputOption()

    override fun help(context: Context): String {
        return "Verify the cases of a SysML v2 model."
    }

    override suspend fun run() {
        val portfolio = backendOptions.portfolio
        logger.info {
            "verify model=${model.path} libraries=$libraries portfolio=${portfolio.id} environment=${backendOptions.resolved} timeout=${backendOptions.timeout}"
        }

        model.check()
        for (library in libraries) {
            checkInputPath("Library", library, fileExtensionProvider.fileExtensions)
        }
        coverageOptions.check()
        artifactOptions.checkOutputDirectory()
        backendOptions.checkAvailable()

        val outputDirectory = artifactOptions.resolvedOutputDirectory
        val (frontend, context) = try {
            val frontend = SysMLv2Frontend.Builder()
                .source(model.path)
                .compiler(compiler)
                .additionalLibraryPaths(libraries)
                .injector(injector)
                .verifierFactory(coverageOptions.recordingWith(injector, verifierFactory))
                .portfolio(portfolio)
                .environment(backendOptions.resolved)
                .timeout(backendOptions.timeout)
                .artifacts(artifactOptions.resolved)
                .outputDirectory(outputDirectory)
                .optimization(compilationOptions.resolved)
                .build()
            frontend to frontend.modelContext
        } catch (exception: Exception) {
            throw CommandExit(ExitCode.Compilation, exception.message ?: exception::class.simpleName)
        }
        val cases = caseSpecificationOptions.collectVerificationCases(context)

        val exitCode = ExitCode.worst(
            cases.map { case ->
                verifyCase(output, case.qualifiedName) {
                    frontend.verify(case).outcome
                }
            },
        )
        if (exitCode != ExitCode.Success) {
            throw CommandExit(exitCode)
        }
    }
}
