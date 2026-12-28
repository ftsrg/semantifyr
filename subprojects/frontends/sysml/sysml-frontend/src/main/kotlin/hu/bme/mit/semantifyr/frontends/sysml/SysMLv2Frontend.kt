/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrModelContext
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.nameMapPath
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eclipse.xtext.resource.FileExtensionProvider
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.nameWithoutExtension
import kotlin.time.Duration
import kotlin.time.measureTimedValue
import kotlin.time.toJavaDuration
import kotlin.time.toKotlinDuration

private val sharedSysMLv2Compiler = SysMLv2Compiler()

private const val SYSML_TRACE_FILE_NAME = "trace.sysml"

class SysMLv2VerificationResult(
    val outcome: VerificationOutcome,
    val tracePath: Path?,
)

class SysMLv2FrontendConfig(
    val sourcePath: Path,
    val variant: SysMLv2Variant,
    val libraryPaths: List<Path>,
    val oxstsInjector: Injector,
    val portfolio: VerificationPortfolio,
    val environment: ExecutionEnvironment,
    val verifierFactory: SemantifyrVerifierFactory,
    val timeout: Duration,
    val optimization: OptimizationConfig,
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

    val timeout: Duration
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
        val verified = try {
            verifier.verify(case, progress)
        } catch (exception: LocatedDiagnosticException) {
            throw relocator().relocate(exception)
        }
        val outcome = withContext(Dispatchers.IO) {
            withRelocatedWarnings(case, verified)
        }
        logger.info { "SysMLv2 case '${case.qualifiedName}' -> ${outcome.report.result.verdict}" }
        if (outcome.report.trace == null) {
            return SysMLv2VerificationResult(outcome, null)
        }
        val tracePath = withContext(Dispatchers.IO) {
            writeSysMLTrace(case, outcome.reportPath)
        }
        return SysMLv2VerificationResult(outcome, tracePath)
    }

    private fun withRelocatedWarnings(case: VerificationCase, outcome: VerificationOutcome): VerificationOutcome {
        val report = outcome.report
        if (report.warnings.isEmpty()) {
            return outcome
        }
        val warnings = try {
            relocator().relocate(report.warnings)
        } catch (exception: Exception) {
            logger.warn(exception) { "The warnings of case ${case.qualifiedName} are not moved to their SysML elements" }
            return outcome
        }
        return VerificationOutcome(report.copy(warnings = warnings), outcome.reportPath, outcome.witness)
    }

    private fun relocator(): SysMLDiagnosticRelocator {
        val nameMapPath = nameMapPath(compiledOxstsPath)
        val qualifiedNameProvider = sysmlConfiguration.oxstsInjector.getInstance(OxstsQualifiedNameProvider::class.java)
        return SysMLDiagnosticRelocator(sysmlConfiguration.sourcePath, qualifiedNameProvider) { names ->
            if (nameMapPath.exists()) {
                compiler.elements(nameMapPath, names)
            } else {
                names.map {
                    null
                }
            }
        }
    }

    private fun writeSysMLTrace(case: VerificationCase, reportPath: Path): Path? {
        val tracePath = reportPath.resolveSibling(SYSML_TRACE_FILE_NAME)
        try {
            compiler.trace(
                sourcePath = sysmlConfiguration.sourcePath,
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
        return sysmlConfiguration.verifierFactory.create(
            sysmlConfiguration.portfolio,
            sysmlConfiguration.environment,
            sysmlConfiguration.timeout.toJavaDuration(),
            sysmlConfiguration.artifacts,
            outputPath,
            sysmlConfiguration.optimization,
        )
    }

    class Builder {
        private val logger by loggerFactory()

        private var sourcePath: Path? = null
        private var variant = SysMLv2Variant.Default
        private var additionalLibraryPaths = emptyList<Path>()
        private var oxstsInjector: Injector? = null
        private var loader: SemantifyrLoader? = null
        private var portfolio: VerificationPortfolio? = null
        private var environment = ExecutionEnvironment.Empty
        private var verifierFactory: SemantifyrVerifierFactory? = null
        private var timeout = SemantifyrVerifier.DEFAULT_TIMEOUT
        private var optimization = SemantifyrVerifier.DEFAULT_OPTIMIZATION
        private var artifacts: ArtifactConfig? = null
        private var outputDirectory: Path? = null
        private var compiledOxstsOverride: Path? = null
        private var compiler = sharedSysMLv2Compiler

        fun source(path: Path): Builder {
            this.sourcePath = path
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

        fun verifierFactory(factory: SemantifyrVerifierFactory): Builder {
            this.verifierFactory = factory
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
            val effectiveLoader = loader ?: effectiveOxstsInjector.getInstance(SemantifyrLoader::class.java)
            val discoverer = effectiveOxstsInjector.getInstance(VerificationCaseDiscoverer::class.java)

            val fileExtensionProvider = effectiveOxstsInjector.getInstance(FileExtensionProvider::class.java)
            val resolvedLibraryPaths = extractVariantLibrary(effectiveOxstsInjector) + additionalLibraryPaths

            val (compiledOxsts, transformationDuration) = measureTimedValue {
                compiledOxstsOverride ?: run {
                    val target = resolvedOutputDirectory
                        .resolve("compiled")
                        .resolve(variant.name.lowercase())
                        .resolve("${resolvedSource.nameWithoutExtension}.${fileExtensionProvider.primaryFileExtension}")
                    compiler.compile(
                        sourcePath = resolvedSource,
                        outputPath = target,
                    )
                }
            }

            logger.info {
                "Building SysMLv2Frontend (variant=${variant.name}, source=$resolvedSource, compiled=$compiledOxsts, libraryPaths=$resolvedLibraryPaths)"
            }

            val sysmlConfiguration = SysMLv2FrontendConfig(
                sourcePath = resolvedSource,
                variant = variant,
                libraryPaths = resolvedLibraryPaths,
                oxstsInjector = effectiveOxstsInjector,
                portfolio = resolvedPortfolio,
                environment = environment,
                verifierFactory = verifierFactory ?: effectiveOxstsInjector.getInstance(SemantifyrVerifierFactory::class.java),
                timeout = timeout,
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

        private fun extractVariantLibrary(injector: Injector): List<Path> {
            val libraryPath = Path.of(
                System.getProperty("user.home"),
                ".semantifyr",
                "sysmlv2",
                variant.name.lowercase(),
            )
            val library = ClasspathBasedOxstsLibrary(
                injector.getInstance(FileExtensionProvider::class.java),
                injector.getInstance(ResourceUriProvider::class.java),
                javaClass.classLoader,
                variant.resourcePrefix,
                libraryPath,
            )
            return listOf(library.extractedLibraryPath)
        }
    }
}
