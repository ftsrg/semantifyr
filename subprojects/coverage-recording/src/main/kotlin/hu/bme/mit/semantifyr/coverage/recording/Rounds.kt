/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.witness.WitnessState
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationInstrumenter
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EF
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.portfolio.LimitedConcurrencyGate
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.path.createDirectories
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark
import kotlin.time.TimeSource.Monotonic.markNow

interface Rounds {
    val isFinished: Boolean

    fun prepare(inlinedOxsts: InlinedOxsts)

    fun settle(result: BackendVerificationResult): Boolean
}

class RoundRunner(
    private val injector: Injector,
    private val portfolio: VerificationPortfolio,
    private val environment: ExecutionEnvironment,
    private val timeout: Duration,
    optimization: OptimizationConfig,
) {
    private val logger by loggerFactory()

    private val compiler = SemantifyrCompiler(injector, ArtifactConfig.NONE, optimization)

    suspend fun <R : Rounds> run(
        case: VerificationCase,
        instrumenter: CompilationInstrumenter,
        directory: Path,
        progress: ProgressContext,
        roundsOf: (FlattenedCompilationContext) -> R,
    ): R? {
        val deadline = markNow() + timeout
        var rounds: R? = null
        try {
            withTimeoutOrNull(timeout) {
                val context = runInterruptible(Dispatchers.IO) {
                    compiler.compile(case.classDeclaration, directory, instrumenter)
                }
                val running = roundsOf(context)
                rounds = running
                ask(running, context, directory, deadline, progress)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            logger.warn(exception) { "[${case.qualifiedName}] the rounds stopped, and what they left open stays undecided" }
        } finally {
            withContext(NonCancellable) {
                delete(directory)
            }
        }
        return rounds
    }

    private suspend fun ask(
        rounds: Rounds,
        context: FlattenedCompilationContext,
        directory: Path,
        deadline: ValueTimeMark,
        progress: ProgressContext,
    ) {
        val gate = LimitedConcurrencyGate(Runtime.getRuntime().availableProcessors())
        var round = 0
        while (!rounds.isFinished) {
            round++
            progress.checkIsCancelled()
            rounds.prepare(context.inlinedOxsts)
            val request = BackendVerificationRequest(
                inlinedOxsts = context.inlinedOxsts,
                artifactOutputPath = directory.resolve("round-$round").createDirectories(),
                flatteningInfo = context.flatteningInfo,
                transitionCallTraces = context.transitionCallTraces,
                timeout = deadline - markNow(),
            )
            val result = portfolio.verify(injector, request, gate, environment, progress) {
                it
            }
            if (!rounds.settle(result)) {
                logger.info { "Round $round decided nothing: ${result.verdict} ${result.message.orEmpty()}" }
                return
            }
        }
        logger.info { "Everything is decided after $round round(s)" }
    }

    private suspend fun delete(directory: Path) {
        // Windows frees a killed tool's files a moment after the tool is gone
        val deleted = withTimeoutOrNull(10.seconds) {
            while (!directory.toFile().deleteRecursively()) {
                delay(50.milliseconds)
            }
        }
        if (deleted == null) {
            logger.warn { "$directory could not be deleted" }
        }
    }
}

class FlagRounds<K>(
    goals: Map<K, Goal>,
) : Rounds {
    val goals = goals.keys

    private val open = goals.toMutableMap()

    val met = linkedSetOf<K>()

    val undecided: Set<K>
        get() {
            return open.keys
        }

    override val isFinished: Boolean
        get() {
            return open.isEmpty()
        }

    override fun prepare(inlinedOxsts: InlinedOxsts) {
        inlinedOxsts.property.expression = anyOpenGoal()
    }

    override fun settle(result: BackendVerificationResult): Boolean {
        if (!result.isTrusted) {
            return false
        }
        if (result.verdict == VerificationVerdict.Failed) {
            open.clear()
            return true
        }
        val witness = result.inlinedWitness
        if (result.verdict != VerificationVerdict.Passed || witness == null) {
            return false
        }
        val states = (listOf(witness.initializedState) + witness.transitionStates).map(::raisedIn)
        val found = open.filterValues { goal ->
            goal.any { alternative ->
                states.any {
                    it.containsAll(alternative)
                }
            }
        }.keys.toSet()
        met += found
        open -= found
        return found.isNotEmpty()
    }

    private fun raisedIn(state: WitnessState): Set<VariableDeclaration> {
        return state.values.filter {
            OxstsUtils.isConstantLiteralTrue(it.value)
        }.map {
            it.variable
        }.toSet()
    }

    private fun anyOpenGoal(): EF {
        return OxstsFactory.createEF().also {
            it.body = open.values.flatten().distinct().map(::allOf).reduce { left, right ->
                OxstsFactory.createBooleanOperator(BooleanOp.OR, left, right)
            }
        }
    }

    private fun allOf(alternative: List<VariableDeclaration>): Expression {
        return alternative.map<VariableDeclaration, Expression> {
            OxstsFactory.createElementReference(it)
        }.reduce { left, right ->
            OxstsFactory.createBooleanOperator(BooleanOp.AND, left, right)
        }
    }
}
