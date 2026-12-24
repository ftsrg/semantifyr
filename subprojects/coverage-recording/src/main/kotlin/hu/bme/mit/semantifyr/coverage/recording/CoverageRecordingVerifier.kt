/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationObserver
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CaseCoverage
import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.StepCoverage
import hu.bme.mit.semantifyr.coverage.writeCoverageFile
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import org.eclipse.emf.ecore.resource.ResourceSet
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.markNow
import kotlin.time.toKotlinDuration

class CoverageConfiguration(
    val upTo: CoverageTime,
    val recordsSteps: Boolean = false,
)

class CoverageRecordingVerifierFactory(
    private val injector: Injector,
    private val coverage: CoverageConfiguration,
) : SemantifyrVerifierFactory(injector) {

    // building the catalogue reads the whole library, which the cases of one context share
    @Volatile
    private var latestCatalogue: LibraryCatalogue? = null

    private fun catalogueOf(resourceSet: ResourceSet): LibraryCatalogue {
        return latestCatalogue?.takeIf {
            it.resourceSet === resourceSet
        } ?: injector.getInstance(LibraryCatalogueBuilder::class.java).build(resourceSet).also {
            latestCatalogue = it
        }
    }

    override fun create(
        portfolio: VerificationPortfolio,
        environment: ExecutionEnvironment,
        timeout: java.time.Duration,
        artifactConfig: ArtifactConfig,
        outputDirectory: Path,
        optimizationConfig: OptimizationConfig,
    ): SemantifyrVerifier {
        val flagRuns = FlagRuns(injector, portfolio, environment, timeout.toKotlinDuration(), optimizationConfig)
        val recording = injector.getInstance(CoverageRecording.Services::class.java).recording(coverage, flagRuns)
        return CoverageRecordingVerifier(recording, ::catalogueOf) { observer ->
            SemantifyrVerifier.Builder()
                .injector(injector)
                .portfolio(portfolio)
                .environment(environment)
                .timeout(timeout)
                .artifacts(artifactConfig)
                .outputDirectory(outputDirectory)
                .optimization(optimizationConfig)
                .compilationObserver(observer)
                .build()
        }
    }
}

class CoverageRecordingVerifier(
    private val recording: CoverageRecording,
    private val catalogueOf: (ResourceSet) -> LibraryCatalogue,
    private val verifierWith: (CompilationObserver) -> SemantifyrVerifier,
) : SemantifyrVerifier {

    private val logger by loggerFactory()

    override suspend fun verify(verificationCase: VerificationCase, progressContext: ProgressContext): VerificationOutcome {
        val catalogue = catalogueOf(verificationCase.classDeclaration.eResource().resourceSet)
        val recorder = recording.recorder(catalogue)
        val outcome = verifierWith(recorder ?: CompilationObserver.None).verify(verificationCase, progressContext)
        // the verdict stands, whatever happens to its coverage
        try {
            val coverage = recording.record(verificationCase, catalogue, recorder, outcome.reportPath.parent, progressContext)
            val path = outcome.reportPath.resolveSibling(COVERAGE_FILE_NAME)
            writeCoverageFile(path, CoverageFile(catalogue.library, coverage))
            logger.info { "[${verificationCase.qualifiedName}] wrote coverage to $path" }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            logger.warn(exception) { "[${verificationCase.qualifiedName}] coverage could not be recorded" }
        }
        return outcome
    }

    override suspend fun verify(inlinedOxsts: InlinedOxsts, progressContext: ProgressContext): VerificationOutcome {
        return verifierWith(CompilationObserver.None).verify(inlinedOxsts, progressContext)
    }
}

class FlagRuns(
    private val injector: Injector,
    private val portfolio: VerificationPortfolio,
    private val environment: ExecutionEnvironment,
    private val timeout: Duration,
    optimization: OptimizationConfig,
) {
    private val compiler = SemantifyrCompiler(injector, ArtifactConfig.NONE, optimization)

    class Answer<K>(
        val goals: Set<K>,
        val met: Set<K>,
        val undecided: Set<K>,
    )

    // null when the time ran out before the flagged model was compiled
    suspend fun <K> ask(
        case: VerificationCase,
        observer: CompilationObserver,
        goalsOf: () -> Map<K, Goal>,
        directory: Path,
        progress: ProgressContext,
    ): Answer<K>? {
        val deadline = markNow() + timeout
        var rounds: Rounds<K>? = null
        var goals = emptySet<K>()
        try {
            withTimeoutOrNull(timeout) {
                val context = runInterruptible(Dispatchers.IO) {
                    compiler.compile(case.classDeclaration, directory, observer)
                }
                val flagged = goalsOf()
                goals = flagged.keys
                val running = Rounds(flagged)
                rounds = running
                running.run(context, portfolio, injector, environment, directory, deadline, progress)
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
        return rounds?.let {
            Answer(goals, it.met, it.undecided.toSet())
        }
    }
}

class CoverageRecording(
    private val configuration: CoverageConfiguration,
    private val services: Services,
    private val flagRuns: FlagRuns,
) {

    class Services @Inject constructor(
        val staticReach: StaticReach,
        val redefinitionHandler: RedefinitionHandler,
        val domainMemberCollectionProvider: DomainMemberCollectionProvider,
        val builtinSymbolResolver: BuiltinSymbolResolver,
        val builtinAnnotationHandler: BuiltinAnnotationHandler,
    ) {
        fun recording(configuration: CoverageConfiguration, flagRuns: FlagRuns): CoverageRecording {
            return CoverageRecording(configuration, this, flagRuns)
        }
    }

    fun recorder(catalogue: LibraryCatalogue): CompilationRecorder? {
        if (configuration.upTo == CoverageTime.Static) {
            return null
        }
        return CompilationRecorder(catalogue, services.redefinitionHandler, services.domainMemberCollectionProvider)
    }

    suspend fun record(
        case: VerificationCase,
        catalogue: LibraryCatalogue,
        recorder: CompilationRecorder?,
        directory: Path,
        progress: ProgressContext,
    ): CaseCoverage {
        val static = CaseCoverage(
            name = case.qualifiedName,
            model = case.classDeclaration.eResource().uri.lastSegment(),
            covered = mapOf(CoverageTime.Static to services.staticReach.reachedBy(case.classDeclaration, catalogue)),
        )
        if (recorder == null || !recorder.isComplete) {
            return static
        }
        val compiled = static.copy(
            covered = static.covered + (CoverageTime.CompileTime to recorder.covered),
            combinations = recorder.combinations,
        )
        if (configuration.upTo != CoverageTime.VerificationTime) {
            return compiled
        }
        progress.reportProgress("Recording the coverage of ${case.qualifiedName}")
        val blocks = askBlocks(case, catalogue, directory, progress)
        val run = blocks?.met.orEmpty().flatten().toSet()
        val undecided = if (blocks == null) {
            decidedByRunning(recorder, catalogue)
        } else {
            blocks.undecided.flatten().toSet()
        }
        val steps = if (configuration.recordsSteps) {
            askSteps(case, catalogue, directory, progress)
        } else {
            null
        }
        return compiled.copy(
            covered = compiled.covered + (CoverageTime.VerificationTime to run),
            unknown = undecided - run,
            steps = steps,
        )
    }

    private fun decidedByRunning(recorder: CompilationRecorder, catalogue: LibraryCatalogue): Set<String> {
        val compiled = recorder.blocks.flatMap {
            it.elements
        }.toSet()
        val branches = catalogue.library.elements.filter {
            it.kind == ElementKind.Branch && it.decidedAt == CoverageTime.VerificationTime && it.owner in compiled
        }.map {
            it.id
        }
        return compiled + branches
    }

    private suspend fun askBlocks(
        case: VerificationCase,
        catalogue: LibraryCatalogue,
        directory: Path,
        progress: ProgressContext,
    ): FlagRuns.Answer<List<String>>? {
        val flags = BlockFlags(catalogue, services.builtinSymbolResolver)
        return flagRuns.ask(case, flags, flags::goals, directory.resolve("coverage-blocks"), progress)
    }

    private suspend fun askSteps(
        case: VerificationCase,
        catalogue: LibraryCatalogue,
        directory: Path,
        progress: ProgressContext,
    ): StepCoverage? {
        val flags = StepFlags(catalogue, services.builtinSymbolResolver, services.builtinAnnotationHandler, services.domainMemberCollectionProvider)
        return flagRuns.ask(case, flags, flags::goals, directory.resolve("coverage-steps"), progress)?.let {
            StepCoverage(it.goals, it.met, it.undecided)
        }
    }
}
