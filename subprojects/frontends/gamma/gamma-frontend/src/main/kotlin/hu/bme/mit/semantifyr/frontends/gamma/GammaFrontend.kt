/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ExecutionTrace
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.serialization.markName
import hu.bme.mit.semantifyr.frontends.gamma.serialization.markQualifiedName
import hu.bme.mit.semantifyr.frontends.gamma.trace.GammaTraceException
import hu.bme.mit.semantifyr.frontends.gamma.trace.GammaTraceGenerator
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.verifier.CompilationFailedException
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.ReportTrace
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.boundedDirectoryName
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.resource.FileExtensionProvider
import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.writeText
import kotlin.time.Duration
import kotlin.time.toJavaDuration
import kotlin.time.toKotlinDuration

private const val MAX_GAMMA_CASE_DIRECTORY_LENGTH = 32

data class GammaVerificationCase(
    val qualifiedName: String,
    val declaration: VerificationCaseDeclaration,
)

class CompiledGammaCase(
    val model: CompiledGammaModel,
    val verificationCase: VerificationCase,
)

class GammaWitness(
    val gammaTrace: ExecutionTrace,
    val gammaTracePath: Path,
)

class GammaVerificationResult(
    val outcome: VerificationOutcome,
    val witness: GammaWitness?,
)

enum class GammaVariant(
    val resourcePrefix: String,
) {
    Default("default"),
}

class GammaFrontendConfig(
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

class GammaFrontend @Inject private constructor(
    private val gammaCompiler: GammaCompiler,
    private val gammaTraceGenerator: GammaTraceGenerator,
    private val semantifyrLoader: SemantifyrLoader,
    private val verificationCaseDiscoverer: VerificationCaseDiscoverer,
    private val gammaFrontendConfiguration: GammaFrontendConfig,
) {

    private val logger by loggerFactory()

    private val oxstsFileExtension = gammaFrontendConfiguration.oxstsInjector.getInstance(FileExtensionProvider::class.java).primaryFileExtension

    val outputDirectory: Path
        get() = gammaFrontendConfiguration.outputDirectory

    val timeout: Duration
        get() = gammaFrontendConfiguration.timeout

    suspend fun verify(
        gammaVerificationCase: GammaVerificationCase,
        progress: ProgressContext = ProgressContext.Silent,
    ): GammaVerificationResult {
        val qualifiedName = gammaVerificationCase.qualifiedName

        logger.info { "Verifying Gamma case '$qualifiedName'" }

        val compiledCase = try {
            compile(gammaVerificationCase)
        } catch (exception: Exception) {
            throw CompilationFailedException(exception)
        }
        val verificationDirectory = caseDirectory(gammaVerificationCase).resolve("verification")
        val semantifyrVerifier = buildVerifier(verificationDirectory)

        val relocator = GammaDiagnosticRelocator(gammaVerificationCase.declaration, compiledCase.model.nameMap)
        val verified = try {
            semantifyrVerifier.verify(compiledCase.verificationCase, progress)
        } catch (exception: LocatedDiagnosticException) {
            throw relocator.relocate(exception)
        }
        val report = verified.report.copy(
            warnings = verified.report.warnings.map {
                relocator.relocate(it)
            },
        )
        val outcome = VerificationOutcome(report, verified.reportPath, verified.witness)
        val witness = outcome.report.trace?.let {
            writeGammaTrace(gammaVerificationCase, it, compiledCase.model, outcome.reportPath.resolveSibling(GAMMA_TRACE_FILE_NAME))
        }
        logger.info { "Gamma case '$qualifiedName' -> ${outcome.report.result.verdict}" }
        return GammaVerificationResult(outcome, witness)
    }

    fun compile(gammaVerificationCase: GammaVerificationCase): CompiledGammaCase {
        val gammaModel = EcoreUtil2.getContainerOfType(gammaVerificationCase.declaration, GammaModelPackage::class.java)
        val compiledModel = gammaCompiler.compileWithImports(gammaModel, caseDirectory(gammaVerificationCase), oxstsFileExtension)

        val context = semantifyrLoader.startContext()
            .loadLibraryPaths(gammaFrontendConfiguration.libraryPaths)
            .loadModelPaths(compiledModel.importedPaths + listOf(compiledModel.modelPath))
            .buildAndResolve()

        val oxstsVerificationCaseName = "${markQualifiedName(gammaModel.name)}::${markName(gammaVerificationCase.declaration.name)}"
        return CompiledGammaCase(compiledModel, verificationCaseDiscoverer.findByQualifiedName(context, oxstsVerificationCaseName))
    }

    private fun writeGammaTrace(
        gammaVerificationCase: GammaVerificationCase,
        reportTrace: ReportTrace,
        compiledModel: CompiledGammaModel,
        gammaTracePath: Path,
    ): GammaWitness? {
        val qualifiedName = gammaVerificationCase.qualifiedName
        try {
            val gammaTrace = gammaTraceGenerator.generate(gammaVerificationCase.declaration, reportTrace, compiledModel.nameMap)
            gammaTracePath.writeText(gammaTraceGenerator.serialize(gammaTrace))
            logger.info { "Gamma case '$qualifiedName' wrote its Gamma trace to '$gammaTracePath'" }
            return GammaWitness(gammaTrace, gammaTracePath)
        } catch (exception: GammaTraceException) {
            logger.warn(exception) { "Gamma case '$qualifiedName' has no Gamma trace: ${exception.message}" }
        } catch (exception: IOException) {
            logger.warn(exception) { "Gamma case '$qualifiedName' has no Gamma trace, '$gammaTracePath' cannot be written" }
        }
        return null
    }

    suspend fun validateWitness(
        gammaVerificationCase: GammaVerificationCase,
        witnessPath: Path,
        portfolio: VerificationPortfolio = gammaFrontendConfiguration.portfolio,
        progress: ProgressContext = ProgressContext.Silent,
    ): VerificationOutcome {
        val qualifiedName = gammaVerificationCase.qualifiedName
        val baseDirectory = caseDirectory(gammaVerificationCase)
        val verificationDirectory = baseDirectory.resolve("verification")
        val verifier = buildVerifier(verificationDirectory, portfolio)

        logger.info { "Validating witness for Gamma case '$qualifiedName' from '$witnessPath'" }

        val backAnnotatedModel = loadWitnessModel(witnessPath, baseDirectory)
        val outcome = verifier.verify(backAnnotatedModel, progress)
        logger.info { "Witness validation for Gamma case '$qualifiedName' -> ${outcome.report.result.verdict}" }
        return outcome
    }

    private fun loadWitnessModel(witnessPath: Path, baseDirectory: Path): InlinedOxsts {
        require(witnessPath.toAbsolutePath().normalize().startsWith(baseDirectory.toAbsolutePath().normalize())) {
            "The witness is not in the directory of its case"
        }
        val compiledModelPath = GammaCompiler.modelPath(baseDirectory, oxstsFileExtension)
        require(witnessPath.isRegularFile()) {
            "Witness file does not exist: '$witnessPath'"
        }
        require(compiledModelPath.isRegularFile()) {
            "Compiled Semantifyr model does not exist: '$compiledModelPath'"
        }
        val importsDirectory = GammaCompiler.importsDirectory(baseDirectory)
        val importedPaths = if (importsDirectory.isDirectory()) {
            importsDirectory.listDirectoryEntries("*.$oxstsFileExtension")
        } else {
            emptyList()
        }

        val context = semantifyrLoader.startContext()
            .loadLibraryPaths(gammaFrontendConfiguration.libraryPaths)
            .loadModelPaths(importedPaths + listOf(compiledModelPath, witnessPath))
            .buildAndResolve()

        return context.modelResources
            .asSequence()
            .flatMap { it.contents.asSequence() }
            .filterIsInstance<InlinedOxsts>()
            .firstOrNull()
            ?: error("Witness file '$witnessPath' did not contain an InlinedOxsts")
    }

    private fun caseDirectory(gammaVerificationCase: GammaVerificationCase): Path {
        return gammaFrontendConfiguration.outputDirectory.resolve(boundedDirectoryName(gammaVerificationCase.qualifiedName, MAX_GAMMA_CASE_DIRECTORY_LENGTH))
    }

    private fun buildVerifier(
        outputPath: Path,
        portfolioOverride: VerificationPortfolio = gammaFrontendConfiguration.portfolio,
    ): SemantifyrVerifier {
        return gammaFrontendConfiguration.verifierFactory.create(
            portfolioOverride,
            gammaFrontendConfiguration.environment,
            gammaFrontendConfiguration.timeout.toJavaDuration(),
            gammaFrontendConfiguration.artifacts,
            outputPath,
            gammaFrontendConfiguration.optimization,
        )
    }

    class Builder {
        private val logger by loggerFactory()

        private var variant = GammaVariant.Default
        private var libraryOverride: List<Path>? = null
        private var gammaInjector: Injector? = null
        private var oxstsInjector: Injector? = null
        private var portfolio: VerificationPortfolio? = null
        private var environment = ExecutionEnvironment.Empty
        private var verifierFactory: SemantifyrVerifierFactory? = null
        private var timeout = SemantifyrVerifier.DEFAULT_TIMEOUT
        private var optimization = SemantifyrVerifier.DEFAULT_OPTIMIZATION
        private var artifacts: ArtifactConfig? = null
        private var outputDirectory: Path? = null

        fun variant(variant: GammaVariant): Builder {
            this.variant = variant
            return this
        }

        fun libraryPaths(paths: List<Path>): Builder {
            this.libraryOverride = paths
            return this
        }

        fun gammaInjector(injector: Injector): Builder {
            this.gammaInjector = injector
            return this
        }

        fun oxstsInjector(injector: Injector): Builder {
            this.oxstsInjector = injector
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

        fun build(): GammaFrontend {
            val resolvedPortfolio = requireNotNull(portfolio) {
                "GammaFrontend.Builder requires .portfolio(...)."
            }
            val resolvedArtifacts = requireNotNull(artifacts) {
                "GammaFrontend.Builder requires .artifacts(...)."
            }
            val resolvedOutputDirectory = requireNotNull(outputDirectory) {
                "GammaFrontend.Builder requires .outputDirectory(...)."
            }
            val effectiveGammaInjector = requireNotNull(gammaInjector) {
                "GammaFrontend.Builder requires .gammaInjector(...)."
            }
            val effectiveOxstsInjector = requireNotNull(oxstsInjector) {
                "GammaFrontend.Builder requires .oxstsInjector(...)."
            }

            val compiler = effectiveGammaInjector.getInstance(GammaCompiler::class.java)
            val traceGenerator = effectiveGammaInjector.getInstance(GammaTraceGenerator::class.java)
            val loader = effectiveOxstsInjector.getInstance(SemantifyrLoader::class.java)
            val discoverer = effectiveOxstsInjector.getInstance(VerificationCaseDiscoverer::class.java)

            val resolvedLibraryPaths = libraryOverride ?: extractVariantLibrary(effectiveOxstsInjector)
            logger.info { "Building GammaFrontend (variant=${variant.name}, libraryPaths=$resolvedLibraryPaths)" }

            val gammaFrontendConfiguration = GammaFrontendConfig(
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

            return GammaFrontend(
                gammaCompiler = compiler,
                gammaTraceGenerator = traceGenerator,
                semantifyrLoader = loader,
                verificationCaseDiscoverer = discoverer,
                gammaFrontendConfiguration = gammaFrontendConfiguration,
            )
        }

        private fun extractVariantLibrary(injector: Injector): List<Path> {
            val libraryPath = Path.of(
                System.getProperty("user.home"),
                ".semantifyr",
                "gamma",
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

    companion object {
        private const val GAMMA_TRACE_FILE_NAME = "trace.get"
    }
}
