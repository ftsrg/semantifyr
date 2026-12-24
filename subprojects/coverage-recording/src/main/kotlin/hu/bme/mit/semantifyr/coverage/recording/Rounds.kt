/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendUnsupportedException
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.witness.WitnessState
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EF
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.portfolio.LimitedConcurrencyGate
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.time.TimeSource.Monotonic.ValueTimeMark
import kotlin.time.TimeSource.Monotonic.markNow

// each round asks whether any open goal can be met and takes all that the witness meets, until none can
class Rounds<K>(
    goals: Map<K, Goal>,
) {
    private val logger by loggerFactory()

    private val open = goals.toMutableMap()

    val met = linkedSetOf<K>()

    val undecided: Set<K>
        get() = open.keys

    suspend fun run(
        context: FlattenedCompilationContext,
        portfolio: VerificationPortfolio,
        injector: Injector,
        environment: ExecutionEnvironment,
        directory: Path,
        deadline: ValueTimeMark,
        progress: ProgressContext,
    ) {
        val gate = LimitedConcurrencyGate(Runtime.getRuntime().availableProcessors())
        var round = 0
        while (open.isNotEmpty()) {
            round++
            progress.checkIsCancelled()
            context.inlinedOxsts.property.expression = anyOpenGoal()
            val request = BackendVerificationRequest(
                inlinedOxsts = context.inlinedOxsts,
                artifactOutputPath = directory.resolve("round-$round").createDirectories(),
                flatteningInfo = context.flatteningInfo,
                transitionCallTraces = context.transitionCallTraces,
                timeout = deadline - markNow(),
            )
            val result = try {
                portfolio.verify(injector, request, gate, environment, progress) {
                    it
                }
            } catch (exception: BackendUnsupportedException) {
                logger.info(exception) { "Round $round is not supported, ${open.size} open" }
                return
            }
            if (!settle(result)) {
                logger.info { "Round $round decided nothing, ${open.size} open: ${result.verdict} ${result.message.orEmpty()}" }
                return
            }
        }
        logger.info { "${met.size} met in $round round(s)" }
    }

    private fun settle(result: BackendVerificationResult): Boolean {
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
