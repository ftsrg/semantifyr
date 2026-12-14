/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendCapabilityChecker
import hu.bme.mit.semantifyr.backend.BackendConfig
import hu.bme.mit.semantifyr.backend.BackendMetrics
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.UnlimitedCapabilityChecker
import hu.bme.mit.semantifyr.backend.VerificationBackend
import hu.bme.mit.semantifyr.backend.VerificationMetadata
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.pipeline.context.TransitionCallTraceMap
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.BackendExecutor
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.executor.ExecutorKey
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import kotlinx.coroutines.delay
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

class FakeExecutor(private val availability: AvailabilityReport) : BackendExecutor {
    override fun checkAvailability(): AvailabilityReport {
        return availability
    }
}

val AvailableKey: ExecutorKey<BackendExecutor> = ExecutorKey("fake-available") {
    FakeExecutor(AvailabilityReport.Available)
}

val UnavailableKey: ExecutorKey<BackendExecutor> = ExecutorKey("fake-unavailable") {
    FakeExecutor(AvailabilityReport.Unavailable("fake is not on PATH"))
}

val OtherUnavailableKey: ExecutorKey<BackendExecutor> = ExecutorKey("fake-also-unavailable", listOf("Install the other fake.")) {
    FakeExecutor(AvailabilityReport.Unavailable("other-fake -V exited with code 1"))
}

class PassingBackend<T : BackendConfig>(
    override val id: String = "passing",
    override val executorKey: ExecutorKey<BackendExecutor> = AvailableKey,
) : VerificationBackend<T>() {
    override val displayName = id

    override fun capabilityChecker(parentInjector: Injector, config: T): BackendCapabilityChecker {
        return UnlimitedCapabilityChecker
    }

    override suspend fun verify(
        parentInjector: Injector,
        config: T,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        return judgedResult(id, VerificationVerdict.Passed, config, request)
    }
}

class FailingBackend<T : BackendConfig>(
    override val id: String = "failing",
    override val executorKey: ExecutorKey<BackendExecutor> = AvailableKey,
) : VerificationBackend<T>() {
    override val displayName = id

    override fun capabilityChecker(parentInjector: Injector, config: T): BackendCapabilityChecker {
        return UnlimitedCapabilityChecker
    }

    override suspend fun verify(
        parentInjector: Injector,
        config: T,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        return judgedResult(id, VerificationVerdict.Failed, config, request)
    }
}

class NotSupportedBackend<T : BackendConfig>(
    override val id: String = "not-supported",
    override val executorKey: ExecutorKey<BackendExecutor> = AvailableKey,
) : VerificationBackend<T>() {
    override val displayName = id

    override fun capabilityChecker(parentInjector: Injector, config: T): BackendCapabilityChecker {
        return UnlimitedCapabilityChecker
    }

    override suspend fun verify(
        parentInjector: Injector,
        config: T,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        return BackendVerificationResult(
            verdict = VerificationVerdict.NotSupported,
            metadata = VerificationMetadata(id, Clock.System.now()),
            metrics = BackendMetrics(),
        )
    }
}

class SlowBackend<T : BackendConfig>(
    override val id: String = "slow",
    override val executorKey: ExecutorKey<BackendExecutor> = AvailableKey,
    private val delayMillis: Long = 10_000,
    private val verdict: VerificationVerdict = VerificationVerdict.Passed,
) : VerificationBackend<T>() {
    override val displayName = id

    override fun capabilityChecker(parentInjector: Injector, config: T): BackendCapabilityChecker {
        return UnlimitedCapabilityChecker
    }

    val invocations = AtomicInteger(0)
    val cancellations = AtomicInteger(0)

    override suspend fun verify(
        parentInjector: Injector,
        config: T,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        invocations.incrementAndGet()
        try {
            delay(delayMillis)
        } catch (cancellation: CancellationException) {
            cancellations.incrementAndGet()
            throw cancellation
        }
        return judgedResult(id, verdict, config, request)
    }
}

data class ScriptedAnswer(
    val after: Duration,
    val verdict: VerificationVerdict,
)

data class ScriptedStart(
    val configuration: String,
    val at: Duration,
    val artifactOutputPath: Path,
)

class ScriptedBackend<T : BackendConfig>(
    override val id: String,
    private val now: () -> Duration,
    private val answers: Map<String, ScriptedAnswer> = emptyMap(),
    override val executorKey: ExecutorKey<BackendExecutor> = AvailableKey,
) : VerificationBackend<T>() {
    override val displayName = id

    override fun capabilityChecker(parentInjector: Injector, config: T): BackendCapabilityChecker {
        return UnlimitedCapabilityChecker
    }

    val starts = mutableListOf<ScriptedStart>()
    val cancellations = mutableListOf<String>()

    override suspend fun verify(
        parentInjector: Injector,
        config: T,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        starts += ScriptedStart(config.id, now(), request.artifactOutputPath)
        val answer = answers[config.id] ?: ScriptedAnswer(Duration.INFINITE, VerificationVerdict.Inconclusive)
        try {
            delay(answer.after)
        } catch (cancellation: CancellationException) {
            cancellations += "${config.id}@${now()}"
            throw cancellation
        }
        return judgedResult(id, answer.verdict, config, request)
    }
}

private fun judgedResult(
    id: String,
    verdict: VerificationVerdict,
    config: BackendConfig,
    request: BackendVerificationRequest,
): BackendVerificationResult {
    return BackendVerificationResult(
        verdict = verdict,
        metadata = VerificationMetadata(id, Clock.System.now()),
        metrics = BackendMetrics(),
        soundness = config.soundness,
        isTrusted = config.soundness.trusts(verdict, request.inlinedOxsts.property.expression),
    )
}

fun stubRequest(
    outputDirectory: Path,
    property: Expression = OxstsFactory.createAG(),
    timeout: Duration = 5.seconds,
): BackendVerificationRequest {
    val inlinedOxsts = OxstsFactory.createInlinedOxsts().also {
        it.property = OxstsFactory.createPropertyDeclaration().also { declaration ->
            declaration.expression = property
        }
    }
    return BackendVerificationRequest(
        inlinedOxsts = inlinedOxsts,
        artifactOutputPath = outputDirectory,
        transitionCallTraces = TransitionCallTraceMap(emptyMap()),
        timeout = timeout,
    )
}

val noReadBack: suspend (BackendVerificationResult) -> BackendVerificationResult = {
    it
}
