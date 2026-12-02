/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.execution.ExecutionEnvironment
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrModelContext
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.nameMapPath
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.xtext.resource.FileExtensionProvider
import java.nio.file.Path
import kotlin.io.path.nameWithoutExtension
import kotlin.time.Duration
import kotlin.time.measureTimedValue
import kotlin.time.toKotlinDuration

private val sharedSysMLv2Compiler = SysMLv2Compiler()

private const val SYSML_TRACE_FILE_NAME = "trace.sysml"

class SysMLv2VerificationResult(
    val outcome: VerificationOutcome,
    val tracePath: Path?,
)

class SysMLv2FrontendConfig(
    val sourcePath: Path,
    val workspace: Path,
    val variant: SysMLv2Variant,
    val libraryPaths: List<Path>,
    val oxstsInjector: Injector,
    val portfolio: VerificationPortfolio,
    val environment: ExecutionEnvironment,
    val timeout: Duration?,
    val maxConcurrency: Int?,
    val optimization: OptimizationConfig?,
    val artifacts: ArtifactConfig,
    val outputDirectory: Path,
)

class SysMLv2Frontend private constructor(
    private val semantifyrLoader: SemantifyrLoader,
    private val verificationCaseDiscoverer: VerificationCaseDiscoverer,
    private val sysmlConfiguration: SysMLv2FrontendConfig,
    private val compiler: SysMLv2Compiler,
    private val compiledOxstsPath: Path,
    val transformationDuration: Duration,
) {

    private val logger by loggerFactory()

    val variant: SysMLv2Variant
        get() = sysmlConfiguration.variant

    val portfolio: VerificationPortfolio
        get() = sysmlConfiguration.portfolio

    val outputDirectory: Path
        get() = sysmlConfiguration.outputDirectory

    val timeout: Duration?
        get() = sysmlConfiguration.timeout

    val modelContext: SemantifyrModelContext by lazy {
        logger.info { "Loading compiled SysMLv2 model context for '$compiledOxstsPath'" }
        semantifyrLoader.startContext()
            .loadLibraryPaths(sysmlConfiguration.libraryPaths)
            .loadModel(compiledOxstsPath)
            .buildAndResolve()
    }

    fun verificationCases(): List<VerificationCase> {
        return verificationCaseDiscoverer.discover(modelContext)
    }

    suspend fun verify(
        case: VerificationCase,
        progress: ProgressContext = ProgressContext.Silent,
    ): SysMLv2VerificationResult {
        val verifier = buildVerifier(sysmlConfiguration.outputDirectory)
        logger.info { "Verifying SysMLv2 case '${case.qualifiedName}' (variant=${variant.name})" }
        val outcome = verifier.verify(case, progress)
        logger.info { "SysMLv2 case '${case.qualifiedName}' -> ${outcome.report.result.verdict}" }
        if (outcome.report.trace == null) {
            return SysMLv2VerificationResult(outcome, null)
        }
        val tracePath = withContext(Dispatchers.IO) {
            writeSysMLTrace(case, outcome.reportPath)
        }
        return SysMLv2VerificationResult(outcome, tracePath)
    }

    // a witness the generator cannot express keeps its verdict, as an artifact the verifier fails to write does
    private fun writeSysMLTrace(case: VerificationCase, reportPath: Path): Path? {
        val tracePath = reportPath.resolveSibling(SYSML_TRACE_FILE_NAME)
        try {
            compiler.trace(
                sourcePath = sysmlConfiguration.sourcePath,
                workspace = sysmlConfiguration.workspace,
                reportPath = reportPath,
                nameMapPath = nameMapPath(compiledOxstsPath),
                outputPath = tracePath,
            )
        } catch (exception: Exception) {
            logger.warn(exception) { "Case ${case.qualifiedName} has no SysML v2 trace" }
            return null
        }
        logger.info { "SysMLv2 case '${case.qualifiedName}' wrote its SysML trace to '$tracePath'" }
        return tracePath
    }

    private fun buildVerifier(outputPath: Path): SemantifyrVerifier {
        val verifierBuilder = SemantifyrVerifier.builder()
            .injector(sysmlConfiguration.oxstsInjector)
            .portfolio(sysmlConfiguration.portfolio)
            .artifacts(sysmlConfiguration.artifacts)
            .outputDirectory(outputPath)
            .environment(sysmlConfiguration.environment)

        sysmlConfiguration.timeout?.let {
            verifierBuilder.timeout(it)
        }
        sysmlConfiguration.maxConcurrency?.let {
            verifierBuilder.maxConcurrency(it)
        }
        sysmlConfiguration.optimization?.let {
            verifierBuilder.optimization(it)
        }

        return verifierBuilder.build()
    }

    class Builder internal constructor() {
        private val logger by loggerFactory()

        private var sourcePath: Path? = null
        private var workspace: Path? = null
        private var variant = SysMLv2Variant.Default
        private var additionalLibraryPaths = emptyList<Path>()
        private var oxstsInjector: Injector? = null
        private var loader: SemantifyrLoader? = null
        private var portfolio: VerificationPortfolio? = null
        private var environment = ExecutionEnvironment.Empty
        private var timeout: Duration? = null
        private var maxConcurrency: Int? = null
        private var optimization: OptimizationConfig? = null
        private var artifacts: ArtifactConfig? = null
        private var outputDirectory: Path? = null
        private var compiledOxstsOverride: Path? = null
        private var compiler = sharedSysMLv2Compiler

        fun source(path: Path): Builder {
            this.sourcePath = path
            return this
        }

        fun workspace(path: Path): Builder {
            this.workspace = path
            return this
        }

        fun variant(variant: SysMLv2Variant): Builder {
            this.variant = variant
            return this
        }

        fun additionalLibraryPaths(paths: List<Path>): Builder {
            this.additionalLibraryPaths = paths
            return this
        }

        fun injector(injector: Injector): Builder {
            this.oxstsInjector = injector
            return this
        }

        fun loader(loader: SemantifyrLoader): Builder {
            this.loader = loader
            return this
        }

        fun portfolio(portfolio: VerificationPortfolio): Builder {
            this.portfolio = portfolio
            return this
        }

        fun environment(environment: ExecutionEnvironment): Builder {
            this.environment = environment
            return this
        }

        fun timeout(timeout: Duration): Builder {
            this.timeout = timeout
            return this
        }

        fun timeout(timeout: java.time.Duration): Builder {
            return timeout(timeout.toKotlinDuration())
        }

        fun maxConcurrency(limit: Int): Builder {
            this.maxConcurrency = limit
            return this
        }

        fun optimization(configuration: OptimizationConfig): Builder {
            this.optimization = configuration
            return this
        }

        fun artifacts(configuration: ArtifactConfig): Builder {
            this.artifacts = configuration
            return this
        }

        fun outputDirectory(path: Path): Builder {
            this.outputDirectory = path
            return this
        }

        fun compiledOxstsPath(path: Path): Builder {
            this.compiledOxstsOverride = path
            return this
        }

        fun compiler(compiler: SysMLv2Compiler): Builder {
            this.compiler = compiler
            return this
        }

        fun build(): SysMLv2Frontend {
            val resolvedSource = requireNotNull(sourcePath) {
                "SysMLv2Frontend.Builder requires .source(...)."
            }
            val resolvedPortfolio = requireNotNull(portfolio) {
                "SysMLv2Frontend.Builder requires .portfolio(...)."
            }
            val resolvedArtifacts = requireNotNull(artifacts) {
                "SysMLv2Frontend.Builder requires .artifacts(...)."
            }
            val resolvedOutputDirectory = requireNotNull(outputDirectory) {
                "SysMLv2Frontend.Builder requires .outputDirectory(...)."
            }
            val effectiveOxstsInjector = requireNotNull(oxstsInjector) {
                "SysMLv2Frontend.Builder requires .injector(...)."
            }
            val resolvedWorkspace = workspace ?: resolvedSource.toAbsolutePath().parent
            val effectiveLoader = loader ?: effectiveOxstsInjector.getInstance(SemantifyrLoader::class.java)
            val discoverer = effectiveOxstsInjector.getInstance(VerificationCaseDiscoverer::class.java)

            val fileExtensionProvider = effectiveOxstsInjector.getInstance(FileExtensionProvider::class.java)
            val resolvedLibraryPaths = extractVariantLibrary(fileExtensionProvider) + additionalLibraryPaths

            val (compiledOxsts, transformationDuration) = measureTimedValue {
                compiledOxstsOverride ?: run {
                    val target = resolvedOutputDirectory
                        .resolve("compiled")
                        .resolve(variant.name.lowercase())
                        .resolve("${resolvedSource.nameWithoutExtension}.${fileExtensionProvider.primaryFileExtension}")
                    compiler.compile(
                        sourcePath = resolvedSource,
                        workspace = resolvedWorkspace,
                        outputPath = target,
                    )
                }
            }

            logger.info {
                "Building SysMLv2Frontend (variant=${variant.name}, source=$resolvedSource, workspace=$resolvedWorkspace, compiled=$compiledOxsts, libraryPaths=$resolvedLibraryPaths)"
            }

            val sysmlConfiguration = SysMLv2FrontendConfig(
                sourcePath = resolvedSource,
                workspace = resolvedWorkspace,
                variant = variant,
                libraryPaths = resolvedLibraryPaths,
                oxstsInjector = effectiveOxstsInjector,
                portfolio = resolvedPortfolio,
                environment = environment,
                timeout = timeout,
                maxConcurrency = maxConcurrency,
                optimization = optimization,
                artifacts = resolvedArtifacts,
                outputDirectory = resolvedOutputDirectory,
            )

            return SysMLv2Frontend(
                semantifyrLoader = effectiveLoader,
                verificationCaseDiscoverer = discoverer,
                sysmlConfiguration = sysmlConfiguration,
                compiler = compiler,
                compiledOxstsPath = compiledOxsts,
                transformationDuration = transformationDuration,
            )
        }

        private fun extractVariantLibrary(fileExtensionProvider: FileExtensionProvider): List<Path> {
            val libraryPath = Path.of(
                System.getProperty("user.home"),
                ".semantifyr",
                "sysmlv2",
                variant.name.lowercase(),
            )
            val library = ClasspathBasedOxstsLibrary(
                fileExtensionProvider,
                javaClass.classLoader,
                variant.resourcePrefix,
                libraryPath,
            )
            return listOf(library.extractedLibraryPath)
        }
    }

    companion object {
        @JvmStatic
        fun builder(): Builder {
            return Builder()
        }
    }
}
