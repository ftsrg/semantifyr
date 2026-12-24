/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.session

import com.google.inject.Inject
import com.google.inject.Singleton
import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.data.VerificationKind
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import io.micrometer.core.instrument.Counter
import io.micrometer.core.instrument.FunctionCounter
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlin.time.Duration
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

@Singleton
class VerificationManager @Inject constructor(
    backendConfig: BackendConfig,
    registry: MeterRegistry,
) {

    private val logger by loggerFactory()

    private val lock = Any()

    private var freePermits = backendConfig.verification.concurrency

    private var waiting = 0

    private val sessionQueues = LinkedHashMap<String, ArrayDeque<PermitRequest>>()

    private val rejected = VerificationKind.entries.associateWith {
        Counter.builder("semantifyr.live.verifications.rejected")
            .tag("kind", it.name.lowercase())
            .register(registry)
    }

    private var saturatedBefore = Duration.ZERO

    private var saturatedSince: TimeSource.Monotonic.ValueTimeMark? = null

    val availablePermits: Int
        get() {
            return synchronized(lock) {
                freePermits
            }
        }

    val maxPermits = backendConfig.verification.concurrency

    val queuedCount: Int
        get() {
            return synchronized(lock) {
                waiting
            }
        }

    val runningCount: Int
        get() {
            return maxPermits - availablePermits
        }

    init {
        Gauge.builder("semantifyr.live.verifications.queued") {
            queuedCount
        }.register(registry)
        Gauge.builder("semantifyr.live.verifications.running") {
            runningCount
        }.register(registry)
        Gauge.builder("semantifyr.live.verifications.limit") {
            maxPermits
        }.register(registry)
        FunctionCounter.builder("semantifyr.live.verifications.saturated", this) {
            it.saturatedSeconds()
        }.baseUnit("seconds").register(registry)
    }

    private fun saturatedSeconds(): Double {
        val saturated = synchronized(lock) {
            val current = saturatedSince?.elapsedNow() ?: Duration.ZERO
            saturatedBefore + current
        }
        return saturated.toDouble(DurationUnit.SECONDS)
    }

    private fun takePermit() {
        freePermits--
        if (freePermits == 0) {
            saturatedSince = TimeSource.Monotonic.markNow()
        }
    }

    private fun returnPermit() {
        saturatedSince?.let {
            saturatedBefore += it.elapsedNow()
        }
        saturatedSince = null
        freePermits++
    }

    fun countRejected(kind: VerificationKind) {
        rejected.getValue(kind).increment()
    }

    fun enqueue(sessionId: String): PermitRequest {
        val request = PermitRequest(sessionId)
        synchronized(lock) {
            if (freePermits > 0 && sessionQueues.isEmpty()) {
                takePermit()
                request.grant()
            } else {
                sessionQueues.getOrPut(sessionId) {
                    ArrayDeque()
                }.addLast(request)
                waiting++
            }
        }
        return request
    }

    suspend fun <T> withPermit(request: PermitRequest, block: suspend () -> T): T {
        try {
            request.awaitGrant()
        } catch (e: CancellationException) {
            abandon(request)
            throw e
        }
        synchronized(lock) {
            request.hold()
        }
        logger.info { "Verification permit acquired (available=$availablePermits/$maxPermits)" }
        try {
            return block()
        } finally {
            synchronized(lock) {
                request.finish()
                releasePermit()
            }
            logger.info { "Verification permit released (available=$availablePermits/$maxPermits)" }
        }
    }

    fun abandon(request: PermitRequest) {
        synchronized(lock) {
            request.abandon(
                whileQueued = {
                    removeQueued(request)
                },
                whileGranted = {
                    releasePermit()
                },
            )
        }
    }

    private fun removeQueued(request: PermitRequest) {
        val queue = sessionQueues[request.sessionId] ?: return
        if (queue.remove(request)) {
            waiting--
        }
        if (queue.isEmpty()) {
            sessionQueues.remove(request.sessionId)
        }
    }

    private fun releasePermit() {
        val longestWaiting = sessionQueues.entries.firstOrNull()
        if (longestWaiting == null) {
            returnPermit()
            return
        }
        val sessionId = longestWaiting.key
        val queue = longestWaiting.value
        sessionQueues.remove(sessionId)
        val next = queue.removeFirst()
        waiting--
        if (queue.isNotEmpty()) {
            sessionQueues[sessionId] = queue
        }
        next.grant()
    }
}

class PermitRequest(
    val sessionId: String,
) {
    private val granted = CompletableDeferred<Unit>()

    private var state = PermitState.Queued

    fun grant() {
        state = PermitState.Granted
        granted.complete(Unit)
    }

    suspend fun awaitGrant() {
        granted.await()
    }

    fun hold() {
        if (state != PermitState.Granted) {
            throw CancellationException("Verification permit request abandoned")
        }
        state = PermitState.Held
    }

    fun finish() {
        state = PermitState.Finished
    }

    fun abandon(whileQueued: () -> Unit, whileGranted: () -> Unit) {
        when (state) {
            PermitState.Queued -> {
                whileQueued()
                state = PermitState.Finished
                granted.cancel()
            }
            PermitState.Granted -> {
                state = PermitState.Finished
                whileGranted()
            }
            PermitState.Held,
            PermitState.Finished,
            -> {
            }
        }
    }

    private enum class PermitState {
        Queued,
        Granted,
        Held,
        Finished,
    }
}
