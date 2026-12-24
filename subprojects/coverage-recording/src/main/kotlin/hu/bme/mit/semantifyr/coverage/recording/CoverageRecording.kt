/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPass
import hu.bme.mit.semantifyr.coverage.CaseCoverage
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.StepCoverage
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.markNow

class FlagRuns(
    private val injector: Injector,
    private val portfolio: VerificationPortfolio,
    private val environment: ExecutionEnvironment,
    private val timeout: Duration,
    optimization: OptimizationConfig,
) {
    // it keeps what the case's own property depends on, and the rounds ask for more
    private val compiler = SemantifyrCompiler(injector, ArtifactConfig.NONE, OptimizationConfig(optimization.enabled - OptimizationPass.DeadCodeRemoval))

    class Answer<K>(
        val goals: Set<K>,
        val met: Set<K>,
        val undecided: Set<K>,
    )

    suspend fun <K> ask(
        case: VerificationCase,
        flags: Flags<*, K>,
        directory: Path,
        progress: ProgressContext,
    ): Answer<K>? {
        val deadline = markNow() + timeout
        var rounds: Rounds<K>? = null
        var goals = emptySet<K>()
        try {
            withTimeoutOrNull(timeout) {
                val context = runInterruptible(Dispatchers.IO) {
                    compiler.compile(case.classDeclaration, directory, flags)
                }
                val asked = flags.goals()
                goals = asked.keys
                val running = Rounds(asked)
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
    injector: Injector,
    private val configuration: CoverageConfiguration,
    private val flagRuns: FlagRuns,
) {
    private val staticReach = injector.getInstance(StaticReach::class.java)
    private val redefinitionHandler = injector.getInstance(RedefinitionHandler::class.java)
    private val domainMemberCollectionProvider = injector.getInstance(DomainMemberCollectionProvider::class.java)
    private val builtinSymbolResolver = injector.getInstance(BuiltinSymbolResolver::class.java)
    private val builtinAnnotationHandler = injector.getInstance(BuiltinAnnotationHandler::class.java)

    fun recorder(catalogue: LibraryCatalogue): CompilationRecorder? {
        if (configuration.upTo == CoverageTime.Static) {
            return null
        }
        return CompilationRecorder(catalogue, redefinitionHandler, domainMemberCollectionProvider)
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
            covered = mapOf(CoverageTime.Static to staticReach.reachedBy(case.classDeclaration, catalogue)),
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
            flaggedElements(recorder, catalogue)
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

    private fun flaggedElements(recorder: CompilationRecorder, catalogue: LibraryCatalogue): Set<String> {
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
        val flags = BlockFlags(catalogue, builtinSymbolResolver)
        return flagRuns.ask(case, flags, directory.resolve("coverage-blocks"), progress)
    }

    private suspend fun askSteps(
        case: VerificationCase,
        catalogue: LibraryCatalogue,
        directory: Path,
        progress: ProgressContext,
    ): StepCoverage? {
        val flags = StepFlags(catalogue, builtinSymbolResolver, builtinAnnotationHandler, domainMemberCollectionProvider)
        return flagRuns.ask(case, flags, directory.resolve("coverage-steps"), progress)?.let {
            StepCoverage(it.goals, it.met, it.undecided)
        }
    }
}
