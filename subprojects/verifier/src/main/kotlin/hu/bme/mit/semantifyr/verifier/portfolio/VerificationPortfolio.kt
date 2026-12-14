/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier.portfolio

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendConfig
import hu.bme.mit.semantifyr.backend.BackendMetrics
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationBackend
import hu.bme.mit.semantifyr.backend.VerificationMetadata
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.executor.ExecutorKey
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.verifier.ProgressContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.time.TimeMark
import kotlin.time.TimeSource

class PortfolioCase(
    val parentInjector: Injector,
    val request: BackendVerificationRequest,
    val gate: ConcurrencyGate,
    val environment: ExecutionEnvironment,
    val progress: ProgressContext,
    val readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
    private val start: TimeMark,
) {
    val time: Duration = request.timeout

    val slots: Int = gate.slots

    fun elapsed(): Duration {
        return start.elapsedNow()
    }

    fun timeLeft(): Duration {
        return (time - elapsed()).coerceAtLeast(Duration.ZERO)
    }
}

class PortfolioScope(
    private val case: PortfolioCase,
) {
    val legs = mutableListOf<LegSpecification>()

    fun leg(name: String, block: suspend () -> BackendVerificationResult) {
        legs += LegSpecification(name, block)
    }

    fun legs(tasks: List<PortfolioTask<*>>) {
        for (task in tasks) {
            leg(task, task.subPath)
        }
    }

    fun leg(task: PortfolioTask<*>, subPath: String) {
        leg(task.leg.id) {
            task.leg.run(case.parentInjector, case.request.withSubPath(subPath), case.environment, case.readBack)
        }
    }
}

class LegSpecification(
    val name: String,
    val block: suspend () -> BackendVerificationResult,
)

sealed interface LegEnd {
    val endedOnItsOwn: Boolean

    data class Finished(val result: BackendVerificationResult) : LegEnd {
        override val endedOnItsOwn = true
    }

    data class Threw(val failure: Throwable) : LegEnd {
        override val endedOnItsOwn = true
    }

    data object Cut : LegEnd {
        override val endedOnItsOwn = false
    }

    data object NeverStarted : LegEnd {
        override val endedOnItsOwn = false
    }
}

data class LegRun(
    val legId: String,
    val stage: String?,
    val end: LegEnd,
)

class PortfolioLeg<T : BackendConfig>(
    val backend: VerificationBackend<T>,
    val config: T,
) {
    val id = "${backend.id}:${config.id}"

    // a run whose witness cannot be read back fails, so the portfolio carries on with its other runs
    suspend fun run(
        parentInjector: Injector,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
        readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
    ): BackendVerificationResult {
        return readBack(backend.verify(parentInjector, config, request, environment))
    }
}

fun BackendVerificationRequest.withSubPath(subpath: String): BackendVerificationRequest {
    return this.copy(artifactOutputPath = artifactOutputPath.resolve(subpath))
}

sealed interface PortfolioOutcome {
    val runs: List<LegRun>

    data class Decided(
        val result: BackendVerificationResult,
        override val runs: List<LegRun> = emptyList(),
    ) : PortfolioOutcome {
        override fun toBackendVerificationResult(startedAt: Instant): BackendVerificationResult {
            return result.copy(
                metadata = result.metadata.copy(startedAt = startedAt),
            )
        }
    }

    data class AllErrored(
        val failures: List<String>,
        override val runs: List<LegRun>,
    ) : PortfolioOutcome {
        override fun toBackendVerificationResult(startedAt: Instant): BackendVerificationResult {
            val firstMessage = failures.firstOrNull() ?: "(no message)"
            val trailingCount = (failures.size - 1).coerceAtLeast(0)
            val summary = if (trailingCount > 0) {
                "$firstMessage (+$trailingCount more)"
            } else {
                firstMessage
            }
            return undecidedResult(startedAt, VerificationVerdict.Errored, "All portfolio jobs errored: $summary")
        }
    }

    data class NoDecision(
        val reason: String,
        override val runs: List<LegRun>,
    ) : PortfolioOutcome {
        override fun toBackendVerificationResult(startedAt: Instant): BackendVerificationResult {
            return undecidedResult(startedAt, VerificationVerdict.Inconclusive, reason)
        }
    }

    data class Unavailable(
        val availability: AvailabilityReport.Unavailable,
    ) : PortfolioOutcome {
        override val runs = emptyList<LegRun>()

        override fun toBackendVerificationResult(startedAt: Instant): BackendVerificationResult {
            val message = (listOf(availability.reason) + availability.hints).joinToString("\n")
            return undecidedResult(startedAt, VerificationVerdict.Inconclusive, message)
        }
    }

    data class TimedOut(
        val reason: String,
        override val runs: List<LegRun>,
    ) : PortfolioOutcome {
        override fun toBackendVerificationResult(startedAt: Instant): BackendVerificationResult {
            return undecidedResult(startedAt, VerificationVerdict.Timeout, reason)
        }
    }

    data class AllNotSupported(
        val reason: String,
        override val runs: List<LegRun>,
    ) : PortfolioOutcome {
        override fun toBackendVerificationResult(startedAt: Instant): BackendVerificationResult {
            return undecidedResult(startedAt, VerificationVerdict.NotSupported, reason)
        }
    }

    fun toBackendVerificationResult(startedAt: Instant): BackendVerificationResult
}

private fun undecidedResult(
    startedAt: Instant,
    verdict: VerificationVerdict,
    message: String,
): BackendVerificationResult {
    return BackendVerificationResult(
        metadata = VerificationMetadata(
            backendId = null,
            startedAt = startedAt,
        ),
        verdict = verdict,
        metrics = BackendMetrics(),
        message = message,
    )
}

private class CaseRun(
    private val work: Job,
) {
    val decided = AtomicReference<BackendVerificationResult?>()

    private val gates = CopyOnWriteArrayList<GateRun>()

    fun openGate(stage: String?, legs: List<LegSpecification>): GateRun {
        val gate = GateRun(stage, legs)
        gates += gate
        return gate
    }

    fun decide(result: BackendVerificationResult) {
        if (decided.compareAndSet(null, result)) {
            work.cancel()
        }
    }

    fun legRuns(): List<LegRun> {
        return gates.flatMap {
            it.legRuns()
        }
    }
}

private class GateRun(
    val stage: String?,
    val legs: List<LegSpecification>,
) {
    val ends = AtomicReferenceArray<LegEnd>(legs.size)

    fun legRuns(): List<LegRun> {
        return legs.mapIndexed { index, leg ->
            LegRun(leg.name, stage, ends.get(index) ?: LegEnd.NeverStarted)
        }
    }
}

private class LegResult(
    val legId: String,
    val result: BackendVerificationResult,
)

private class StagePlan(
    val stage: PortfolioStage,
    val throughTasks: List<PortfolioTask<*>>,
    val ownLegs: List<StageLeg>,
)

// a task listed in stages in a row runs once, from the first of them, in a gate of its own beside the stages
private fun planStages(stages: List<PortfolioStage>, available: List<PortfolioTask<*>>): List<StagePlan> {
    fun listedIn(task: PortfolioTask<*>, stageIndex: Int): Boolean {
        return stageIndex in stages.indices && stages[stageIndex].lists(task)
    }

    return stages.mapIndexed { index, stage ->
        val throughTasks = stage.legs.map {
            it.task
        }.filter {
            it in available && listedIn(it, index + 1) && !listedIn(it, index - 1)
        }
        val ownLegs = stage.legs.filter {
            it.task in available && !listedIn(it.task, index + 1) && !listedIn(it.task, index - 1)
        }
        StagePlan(stage, throughTasks, ownLegs)
    }
}

abstract class VerificationPortfolio(
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {

    protected val logger by loggerFactory()

    abstract val id: String
    abstract val displayName: String
    abstract val description: String
    abstract val legs: List<PortfolioLeg<*>>

    val executorKeys: Set<ExecutorKey<*>>
        get() = legs.map {
            it.backend.executorKey
        }.toSet()

    open fun availability(environment: ExecutionEnvironment = ExecutionEnvironment.Empty): AvailabilityReport {
        val reports = executorKeys.map {
            environment.availability(it)
        }
        if (reports.any { it is AvailabilityReport.Available }) {
            return AvailabilityReport.Available
        }
        val unavailable = reports.filterIsInstance<AvailabilityReport.Unavailable>()
        if (unavailable.size == 1) {
            return unavailable.single()
        }
        val reasons = unavailable.map {
            it.reason
        }.distinct()
        val listedReasons = when (reasons.size) {
            1 -> reasons.single()
            2 -> reasons.joinToString(" and ")
            else -> "${reasons.dropLast(1).joinToString(", ")}, and ${reasons.last()}"
        }
        return AvailabilityReport.Unavailable(
            reason = "No backend can run: $listedReasons",
            hints = unavailable.flatMap {
                it.hints
            }.distinct(),
        )
    }

    abstract suspend fun verify(
        parentInjector: Injector,
        request: BackendVerificationRequest,
        gate: ConcurrencyGate,
        environment: ExecutionEnvironment,
        progress: ProgressContext,
        readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
    ): BackendVerificationResult

    protected fun startCase(
        parentInjector: Injector,
        request: BackendVerificationRequest,
        gate: ConcurrencyGate,
        environment: ExecutionEnvironment,
        progress: ProgressContext,
        readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
    ): PortfolioCase {
        return PortfolioCase(parentInjector, request, gate, environment, progress, readBack, timeSource.markNow())
    }

    protected suspend fun firstDecisive(
        case: PortfolioCase,
        window: Duration = Duration.INFINITE,
        stage: String? = null,
        block: PortfolioScope.() -> Unit,
    ): PortfolioOutcome {
        val run = runCase {
            firstDecisive(it, case, window, stage, block)
        }
        val decided = run.decided.get()
        return if (decided != null) {
            PortfolioOutcome.Decided(decided, run.legRuns())
        } else {
            classify(run.legRuns(), describedBound(case, window))
        }
    }

    private suspend fun firstDecisive(
        run: CaseRun,
        case: PortfolioCase,
        window: Duration,
        stage: String?,
        block: PortfolioScope.() -> Unit,
    ) {
        val scope = PortfolioScope(case)
        scope.block()

        require(scope.legs.isNotEmpty()) { "$id: firstDecisive requires at least one job" }
        logger.info { "$id: firstDecisive over ${scope.legs.size} job(s)${stageSuffix(stage)}, window=${describedBound(case, window)}" }

        race(run, case, window, stage, scope) {
            if (it.result.isTrusted) {
                logger.info { "$id: ${it.legId} produced trusted ${it.result.verdict}" }
                it.result
            } else {
                null
            }
        }
    }

    protected suspend fun firstNDecisive(
        count: Int,
        case: PortfolioCase,
        window: Duration = Duration.INFINITE,
        stage: String? = null,
        block: PortfolioScope.() -> Unit,
    ): PortfolioOutcome {
        val scope = PortfolioScope(case)
        scope.block()

        require(scope.legs.isNotEmpty()) { "$id: firstNDecisive requires at least one job" }
        logger.info { "$id: firstNDecisive(n=$count) over ${scope.legs.size} job(s)${stageSuffix(stage)}, window=${describedBound(case, window)}" }

        val decisive = mutableListOf<LegResult>()
        val run = runCase { run ->
            race(run, case, window, stage, scope) {
                if (!it.result.isTrusted) {
                    return@race null
                }
                decisive += it
                if (decisive.size < count) {
                    return@race null
                }
                val allAgree = decisive.map { decided ->
                    decided.result.verdict
                }.distinct().size == 1
                if (allAgree) {
                    decisive.first().result
                } else {
                    logger.warn { "$id: firstNDecisive(n=$count) disagreement among the first $count decisive results (${describeVerdicts(decisive)})" }
                    null
                }
            }
        }
        val decided = run.decided.get()

        return when {
            decided != null -> PortfolioOutcome.Decided(decided, run.legRuns())
            decisive.size >= count -> PortfolioOutcome.NoDecision("$id: firstNDecisive(n=$count) disagreement (${describeVerdicts(decisive)})", run.legRuns())
            else -> classify(run.legRuns(), describedBound(case, window))
        }
    }

    protected suspend fun all(
        case: PortfolioCase,
        window: Duration = Duration.INFINITE,
        stage: String? = null,
        block: PortfolioScope.() -> Unit,
    ): PortfolioOutcome {
        val scope = PortfolioScope(case)
        scope.block()

        require(scope.legs.isNotEmpty()) { "$id: all requires at least one job" }
        logger.info { "$id: all over ${scope.legs.size} job(s)${stageSuffix(stage)}, window=${describedBound(case, window)}" }

        val runs = runCase {
            race(it, case, window, stage, scope) {
                null
            }
        }.legRuns()

        val decisive = runs.mapNotNull {
            val end = it.end
            if (end is LegEnd.Finished && end.result.isDecisive) {
                LegResult(it.legId, end.result)
            } else {
                null
            }
        }
        val trusted = decisive.filter {
            it.result.isTrusted
        }
        return when {
            trusted.isEmpty() -> classify(runs, describedBound(case, window))
            trusted.map { it.result.verdict }.distinct().size > 1 -> {
                val breakdown = trusted.joinToString(", ") {
                    "${it.legId}=${it.result.verdict} (${it.result.soundness})"
                }
                logger.warn { "$id: trusted verdicts disagree ($breakdown), one of these legs is unsound" }
                PortfolioOutcome.Decided(
                    BackendVerificationResult(
                        verdict = VerificationVerdict.Errored,
                        metadata = VerificationMetadata(
                            backendId = null,
                            startedAt = trusted.first().result.metadata.startedAt,
                        ),
                        message = "Portfolio '$id' saw trusted verdicts disagree: $breakdown",
                    ),
                    runs,
                )
            }
            else -> {
                val agreed = trusted.first()
                val overruled = decisive.filter {
                    it.result.verdict != agreed.result.verdict
                }
                if (overruled.isEmpty()) {
                    PortfolioOutcome.Decided(agreed.result, runs)
                } else {
                    val breakdown = overruled.joinToString(", ") {
                        "${it.legId}=${it.result.verdict} (not trusted, ${it.result.soundness})"
                    }
                    logger.info { "$id: resolved to ${agreed.result.verdict} over $breakdown" }
                    PortfolioOutcome.Decided(agreed.result.copy(message = "Portfolio '$id' resolved to ${agreed.result.verdict} from ${agreed.legId} over $breakdown"), runs)
                }
            }
        }
    }

    protected suspend fun staged(case: PortfolioCase, stages: PortfolioStages): PortfolioOutcome {
        val availability = availability(case.environment)
        if (availability is AvailabilityReport.Unavailable) {
            logger.info { "$id: no available backends on this host" }
            return PortfolioOutcome.Unavailable(availability)
        }
        val available = availableTasks(stages.tasks, case.environment)
        if (available.size <= case.slots) {
            logger.info { "$id: racing ${available.size} configurations on ${case.slots} slots (timeout ${case.time})" }
            case.progress.reportProgress("racing ${available.size} backend configurations")
            return firstDecisive(case) {
                legs(available)
            }
        }
        return runStages(case, stages.stages, available)
    }

    protected fun availableTasks(tasks: List<PortfolioTask<*>>, environment: ExecutionEnvironment): List<PortfolioTask<*>> {
        return tasks.filter {
            val availability = environment.availability(it.leg.backend.executorKey)
            if (availability is AvailabilityReport.Unavailable) {
                logger.info { "$id: skipping ${it.leg.id}: ${availability.reason}" }
            }
            availability.isUsable
        }
    }

    protected fun undecided(runs: List<LegRun>): PortfolioOutcome {
        return classify(runs, null)
    }

    private suspend fun runStages(
        case: PortfolioCase,
        stages: List<PortfolioStage>,
        available: List<PortfolioTask<*>>,
    ): PortfolioOutcome {
        val plans = planStages(stages, available)
        val caseRun = runCase { run ->
            fun endedOnItsOwn(task: PortfolioTask<*>): Boolean {
                return run.legRuns().any {
                    it.legId == task.leg.id && it.end.endedOnItsOwn
                }
            }

            val pendingThrough = mutableListOf<PortfolioTask<*>>()
            for (plan in plans) {
                val stage = plan.stage
                pendingThrough += plan.throughTasks
                val window = stage.window(case)
                if (minOf(window, case.timeLeft()) < stage.skippedUnder) {
                    logger.info { "$id: skipping the ${stage.name} stage, its window of $window is shorter than ${stage.skippedUnder}" }
                    continue
                }
                if (pendingThrough.isNotEmpty()) {
                    val throughTasks = pendingThrough.toList()
                    pendingThrough.clear()
                    launch {
                        runGate(run, stage, "running from the ${stage.name} stage", throughTasks, Duration.INFINITE, case)
                    }
                }
                val stageTasks = plan.ownLegs.filter { stageLeg ->
                    !endedOnItsOwn(stageLeg.task) && stageLeg.unlessEndedOnItsOwn.none {
                        endedOnItsOwn(it)
                    }
                }.map {
                    it.task
                }
                if (stageTasks.isEmpty()) {
                    logger.info { "$id: the ${stage.name} stage has no configuration of its own to start" }
                    continue
                }
                runGate(run, stage, "${stage.name} stage", stageTasks, window, case)
            }
        }
        val decided = caseRun.decided.get()
        return if (decided != null) {
            PortfolioOutcome.Decided(decided, caseRun.legRuns())
        } else {
            undecided(caseRun.legRuns())
        }
    }

    private suspend fun runGate(
        run: CaseRun,
        stage: PortfolioStage,
        label: String,
        tasks: List<PortfolioTask<*>>,
        window: Duration,
        case: PortfolioCase,
    ) {
        val within = if (window.isInfinite()) {
            "until the case's time runs out"
        } else {
            "within $window"
        }
        logger.info { "$id: $label, racing ${tasks.size} configurations on ${case.slots} slots $within" }
        case.progress.reportProgress("$label: racing ${tasks.size} backend configurations $within")
        firstDecisive(run, case, window, label) {
            for (task in tasks) {
                leg(task, "${stage.name}/${task.subPath}")
            }
        }
    }

    private suspend fun runCase(body: suspend CoroutineScope.(CaseRun) -> Unit): CaseRun {
        lateinit var run: CaseRun
        coroutineScope {
            launch {
                run = CaseRun(coroutineContext.job)
                body(run)
            }
        }
        return run
    }

    private suspend fun race(
        run: CaseRun,
        case: PortfolioCase,
        window: Duration,
        stage: String?,
        scope: PortfolioScope,
        onResult: (LegResult) -> BackendVerificationResult?,
    ) = coroutineScope {
        val legs = scope.legs
        val total = legs.size
        val gate = run.openGate(stage, legs)
        val lock = Any()
        val progressPrefix = if (stage == null) {
            ""
        } else {
            "$stage: "
        }
        var ended = 0

        val jobs = legs.mapIndexed { index, leg ->
            launch {
                case.gate.withPermit {
                    ensureActive()
                    gate.ends.set(index, LegEnd.Cut)
                    val end = runLeg(leg)
                    gate.ends.set(index, end)
                    val decision = synchronized(lock) {
                        ended++
                        if (end is LegEnd.Finished) {
                            case.progress.reportProgress("${progressPrefix}result $ended/$total: ${end.result.verdict}")
                            onResult(LegResult(leg.name, end.result))
                        } else {
                            null
                        }
                    }
                    if (decision != null) {
                        run.decide(decision)
                    }
                }
            }
        }

        withTimeoutOrNull(minOf(window, case.timeLeft())) {
            jobs.joinAll()
        }
        coroutineContext.cancelChildren()
    }

    private suspend fun runLeg(leg: LegSpecification): LegEnd {
        return try {
            LegEnd.Finished(leg.block())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            logger.warn { "$id: ${leg.name} threw ${throwable::class.simpleName}: ${throwable.message ?: ""}" }
            LegEnd.Threw(throwable)
        }
    }

    private fun classify(runs: List<LegRun>, bound: Duration?): PortfolioOutcome {
        if (runs.isEmpty()) {
            return PortfolioOutcome.NoDecision("$id: no leg ran", runs)
        }
        val lastRuns = runs.groupBy {
            it.legId
        }.values.map {
            it.last()
        }
        val lastResults = lastRuns.mapNotNull {
            (it.end as? LegEnd.Finished)?.let { finished ->
                LegResult(it.legId, finished.result)
            }
        }
        val observed = describeObserved(runs)
        val timedOutLegs = lastResults.filter {
            it.result.verdict == VerificationVerdict.Timeout
        }
        return when {
            lastRuns.any { !it.end.endedOnItsOwn } -> {
                val reason = if (bound == null) {
                    "$id: no trusted verdict$observed"
                } else {
                    "$id: no trusted verdict within $bound$observed"
                }
                PortfolioOutcome.TimedOut(reason, runs)
            }
            lastResults.size == lastRuns.size && lastResults.all { it.result.verdict == VerificationVerdict.NotSupported } -> {
                val legs = lastResults.joinToString(", ") {
                    "${it.legId} (${it.result.message ?: "no construct reported"})"
                }
                PortfolioOutcome.AllNotSupported("$id: every leg reported NotSupported: $legs", runs)
            }
            lastRuns.all { it.end is LegEnd.Threw || (it.end as? LegEnd.Finished)?.result?.verdict == VerificationVerdict.Errored } -> {
                val failures = lastRuns.map {
                    when (val end = it.end) {
                        is LegEnd.Threw -> "${it.legId}: ${end.failure::class.simpleName}: ${end.failure.message ?: ""}"
                        is LegEnd.Finished -> "${it.legId}: ${end.result.message ?: ""}"
                        else -> error("only failed legs reach here")
                    }
                }
                PortfolioOutcome.AllErrored(failures, runs)
            }
            timedOutLegs.isNotEmpty() -> {
                val legs = timedOutLegs.joinToString(", ") {
                    it.legId
                }
                PortfolioOutcome.TimedOut("$id: no trusted verdict, timed out: $legs$observed", runs)
            }
            else -> PortfolioOutcome.NoDecision("$id: no trusted verdict$observed", runs)
        }
    }

    private fun describeVerdicts(results: List<LegResult>): String {
        return results.joinToString(", ") {
            "${it.legId}=${it.result.verdict}"
        }
    }

    private fun describeObserved(runs: List<LegRun>): String {
        val stages = runs.groupBy {
            it.stage
        }
        if (stages.keys == setOf(null)) {
            return ", observed ${describeRuns(runs)}"
        }
        val described = stages.entries.joinToString("; ") { (stage, stageRuns) ->
            "$stage: ${describeRuns(stageRuns)}"
        }
        return ", observed $described"
    }

    private fun describeRuns(runs: List<LegRun>): String {
        return runs.joinToString(", ") {
            describeRun(it)
        }
    }

    private fun describeRun(run: LegRun): String {
        return when (val end = run.end) {
            is LegEnd.Finished -> {
                val result = end.result
                if (result.isDecisive && !result.isTrusted) {
                    "${run.legId}=${result.verdict} (not trusted, ${result.soundness})"
                } else {
                    "${run.legId}=${result.verdict}"
                }
            }
            is LegEnd.Threw -> "${run.legId} threw ${end.failure::class.simpleName}"
            LegEnd.Cut -> "${run.legId} cut"
            LegEnd.NeverStarted -> "${run.legId} never started"
        }
    }

    private fun describedBound(case: PortfolioCase, window: Duration): Duration {
        return minOf(window, case.time)
    }

    private fun stageSuffix(stage: String?): String {
        return if (stage == null) {
            ""
        } else {
            " in $stage"
        }
    }
}
