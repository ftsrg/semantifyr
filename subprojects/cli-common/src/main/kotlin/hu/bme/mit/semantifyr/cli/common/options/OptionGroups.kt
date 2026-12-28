/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common.options

import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.registerCloseable
import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.convert
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.long
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.clikt.parameters.types.restrictTo
import hu.bme.mit.semantifyr.backends.theta.executor.THETA_DEFAULT_IMAGE
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorChoice
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaXstsExecutor
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactKind
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactPreset
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.CompilationStepsConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPass
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrModelContext
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.discovery.CaseFilter
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteExisting
import kotlin.io.path.isWritable
import kotlin.io.path.listDirectoryEntries
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class VerificationCaseSpecificationOptionGroup(
    private val verificationCaseDiscoverer: VerificationCaseDiscoverer,
) : OptionGroup("Case selection") {
    val caseNames by option("--case-name")
        .multiple()
        .help("Qualified name of a case, repeatable.")

    fun collectVerificationCases(context: SemantifyrModelContext, filter: CaseFilter = CaseFilter.All): List<VerificationCase> {
        if (caseNames.isNotEmpty()) {
            return caseNames.map {
                verificationCaseDiscoverer.findByQualifiedNameOrNull(context, it)
                    ?: throw CommandExit(ExitCode.Input, "No verification case is named '$it'.")
            }
        }
        val cases = verificationCaseDiscoverer.discover(context, filter)
        if (cases.isEmpty()) {
            throw CommandExit(ExitCode.Input, "No verification case matches the selection.")
        }
        return cases
    }
}

class ArtifactOptionGroup : OptionGroup("Artifact options") {
    val artifactDirectory by option("-d", "--artifact-directory")
        .path(canBeFile = false, canBeDir = true)
        .help("Where each case's artifacts and report are written; a new temporary directory by default.")

    val artifactPreset by option("--artifacts")
        .choice(
            ArtifactPreset.entries.associateBy {
                it.wireName
            },
        )
        .default(ArtifactPreset.All, defaultForHelp = ArtifactPreset.All.wireName)
        .help("Which artifacts are written: none, all, or debug, which also writes the model after every compiler pass and is slow.")

    val enableArtifacts by option("--enable-artifact")
        .kebabCaseEnum<ArtifactKind>()
        .multiple()
        .help("An artifact to write, repeatable.")

    val disableArtifacts by option("--disable-artifact")
        .kebabCaseEnum<ArtifactKind>()
        .multiple()
        .help("An artifact to skip, repeatable.")

    private val temporaryDirectory = lazy {
        createTemporaryDirectory()
    }

    val resolvedOutputDirectory: Path
        get() = artifactDirectory ?: temporaryDirectory.value

    val resolved by lazy {
        val resolved = artifactPreset.config.enabled + enableArtifacts.toSet() - disableArtifacts.toSet()
        val compilationSteps = if (ArtifactKind.CompilationStep in resolved) {
            CompilationStepsConfig.All
        } else {
            CompilationStepsConfig.Off
        }
        ArtifactConfig(enabled = resolved, enabledCompilationSteps = compilationSteps)
    }

    private fun createTemporaryDirectory(): Path {
        val root = Path(System.getProperty("java.io.tmpdir"))
        try {
            return createTempDirectory(root, "semantifyr-")
        } catch (exception: IOException) {
            throw CommandExit(ExitCode.Output, "A temporary artifact directory cannot be created in '$root': ${exception.message}")
        }
    }

    fun removeTemporaryDirectoryIfEmpty() {
        if (!temporaryDirectory.isInitialized()) {
            return
        }
        val directory = temporaryDirectory.value
        if (directory.listDirectoryEntries().isEmpty()) {
            directory.deleteExisting()
        }
    }

    fun checkOutputDirectory() {
        // the temporary directory is created at first use, so a command that stops before leaves none
        val directory = artifactDirectory ?: return
        try {
            directory.createDirectories()
        } catch (exception: IOException) {
            throw CommandExit(ExitCode.Output, "Artifact directory '$directory' cannot be written: ${exception.message}")
        }
        if (!directory.isWritable()) {
            throw CommandExit(ExitCode.Output, "Artifact directory '$directory' cannot be written.")
        }
    }
}

class BackendOptionGroup(
    portfolioProvider: PortfolioProvider,
) : OptionGroup("Backend options") {
    val portfolio by option("--portfolio")
        .convert("id") { id ->
            portfolioProvider.byIdOrNull(id) ?: fail(
                context.localization.invalidChoice(
                    id,
                    portfolioProvider.portfolios.map {
                        it.id
                    },
                ),
            )
        }
        .default(portfolioProvider.defaultPortfolio, defaultForHelp = portfolioProvider.defaultPortfolio.id)
        .help("The portfolio, the strategy for the backend runs; the portfolios command lists them.")

    val thetaExecutor by option("--theta-executor")
        .choice(
            ThetaExecutorChoice.entries.associateBy {
                it.wireName
            },
        )
        .default(ThetaExecutorChoice.Auto, defaultForHelp = ThetaExecutorChoice.Auto.wireName)
        .help("How to run Theta: shell runs theta-xsts-cli from PATH, docker runs its image, auto tries PATH first.")

    val thetaDockerImage by option("--theta-docker-image")
        .default(THETA_DEFAULT_IMAGE)
        .help("The Theta image Docker runs.")

    val timeoutSeconds by option("-t", "--timeout-seconds")
        .long()
        .restrictTo(min = 1L)
        .default(SemantifyrVerifier.DEFAULT_TIMEOUT_SECONDS)
        .help("Timeout per case, in seconds.")

    val timeout: Duration
        get() = timeoutSeconds.seconds

    val resolved by lazy {
        ExecutionEnvironment.builder()
            .put(ThetaExecutorKey) {
                ThetaXstsExecutor.of(thetaExecutor, thetaDockerImage)
            }
            .build()
    }

    // the environment is closed when the command ends, however it ends
    override fun postValidate(context: Context) {
        super.postValidate(context)
        context.registerCloseable(resolved)
    }

    fun checkAvailable() {
        val availability = portfolio.availability(resolved)
        if (availability is AvailabilityReport.Unavailable) {
            val hints = availability.hints.joinToString("") {
                "\n  - $it"
            }
            throw CommandExit(ExitCode.Errored, "Portfolio '${portfolio.id}' is unavailable: ${availability.reason}$hints")
        }
    }
}

class CompilationOptionGroup : OptionGroup("Compilation options") {
    val optimizationPreset by option("--optimization")
        .choice(
            OptimizationPreset.entries.associateBy {
                it.wireName
            },
        )
        .default(OptimizationPreset.All, defaultForHelp = OptimizationPreset.All.wireName)
        .help("Which optimization passes run: none or all.")

    val enableOptimizations by option("--enable-optimization")
        .kebabCaseEnum<OptimizationPass>()
        .multiple()
        .help("An optimization pass to run, repeatable.")

    val disableOptimizations by option("--disable-optimization")
        .kebabCaseEnum<OptimizationPass>()
        .multiple()
        .help("An optimization pass to skip, repeatable.")

    val resolved by lazy {
        val resolved = optimizationPreset.config.enabled + enableOptimizations.toSet() - disableOptimizations.toSet()
        OptimizationConfig(enabled = resolved)
    }
}
