/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.session

import hu.bme.mit.semantifyr.backend.BackendMetrics
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.pipeline.context.CompilationMetrics
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseRequest
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationStatus
import hu.bme.mit.semantifyr.lang.ide.server.wire.WitnessValidationResult
import hu.bme.mit.semantifyr.lang.ide.server.wire.WitnessValidationStatus
import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.VerificationConfig
import hu.bme.mit.semantifyr.live.backend.data.VerificationKind
import hu.bme.mit.semantifyr.live.backend.data.VerificationState
import hu.bme.mit.semantifyr.live.backend.exceptions.WorkspaceUriException
import hu.bme.mit.semantifyr.live.backend.lsp.service.SessionLanguageClient
import hu.bme.mit.semantifyr.live.backend.testing.LspWire
import hu.bme.mit.semantifyr.live.backend.utils.withSessionIdMdc
import hu.bme.mit.semantifyr.verifier.ReportKind
import hu.bme.mit.semantifyr.verifier.VerificationMetrics
import hu.bme.mit.semantifyr.verifier.VerifierMetrics
import hu.bme.mit.semantifyr.verifier.fakeVerificationReport
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withContext
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.slf4j.MDC
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.milliseconds

class SessionVerificationManagerTest {

    private val documentUri = "file:///workspace/snippet.semantifyr"

    private val witnessUri = "file:///workspace/.artifacts/snippet.CaseA/witness.semantifyr"

    private val registry = SimpleMeterRegistry()

    private var manager = managerOf(VerificationConfig(concurrency = 1))

    private fun managerOf(verification: VerificationConfig): SessionVerificationManager {
        val config = BackendConfig(verification = verification)
        return SessionVerificationManager(
            config,
            VerificationManager(config, SimpleMeterRegistry()),
            mock<SessionContext> {
                on { sessionId } doReturn "session"
            },
            SessionRunContext(),
            SessionClient().apply {
                attach(mock<SessionLanguageClient>())
            },
            registry,
        )
    }

    private suspend fun launch(
        kind: VerificationKind,
        uri: String,
        line: Int,
        work: suspend () -> Any?,
    ): CompletableFuture<Any?> {
        return withSessionScope {
            manager.launch(VerificationCaseRequest(uri, LspWire.range(startLine = line, endLine = line), "smart"), kind, work)
        }
    }

    private fun result(kind: VerificationKind): Any {
        return when (kind) {
            VerificationKind.Verify -> VerificationCaseResult(VerificationStatus.PASSED, null, "smart", null, null, null, null)
            VerificationKind.Validate -> WitnessValidationResult(WitnessValidationStatus.VALID, null, "smart", null)
        }
    }

    private suspend fun occupyGate(): CompletableDeferred<Unit> {
        val running = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        launch(VerificationKind.Verify, documentUri, 100) {
            running.complete(Unit)
            release.await()
            result(VerificationKind.Verify)
        }
        running.await()
        return release
    }

    private fun assertSuperseded(kind: VerificationKind, result: Any?) {
        when (kind) {
            VerificationKind.Verify -> {
                val verification = result as VerificationCaseResult
                assertThat(verification.status()).isEqualTo(VerificationStatus.CANCELLED)
                assertThat(verification.message()).contains("superseded")
            }
            VerificationKind.Validate -> {
                val validation = result as WitnessValidationResult
                assertThat(validation.status()).isEqualTo(WitnessValidationStatus.CANCELLED)
                assertThat(validation.message()).contains("superseded")
            }
        }
    }

    @ParameterizedTest
    @EnumSource(VerificationKind::class)
    suspend fun `a queued request is superseded by a newer one of the same kind and location`(kind: VerificationKind) {
        val release = occupyGate()
        val runs = AtomicInteger()
        val older = launch(kind, documentUri, 1) {
            runs.incrementAndGet()
            result(kind)
        }
        val newer = launch(kind, documentUri, 1) {
            runs.incrementAndGet()
            result(kind)
        }

        assertSuperseded(kind, older.await())
        release.complete(Unit)
        assertThat(newer.await()).isEqualTo(result(kind))
        assertThat(runs.get()).isEqualTo(1)
    }

    @Test
    suspend fun `the work logs under the session and verification ids`() {
        var sessionId: String? = null
        var verificationId: String? = null

        withContext(withSessionIdMdc("session")) {
            launch(VerificationKind.Verify, documentUri, 1) {
                sessionId = MDC.get("sessionId")
                verificationId = MDC.get("verificationId")
                result(VerificationKind.Verify)
            }
        }.await()

        assertThat(sessionId).isEqualTo("session")
        assertThat(verificationId).isNotBlank()
    }

    @Test
    suspend fun `queued requests for other cases are kept`() {
        val release = occupyGate()
        val first = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }
        val second = launch(VerificationKind.Verify, documentUri, 2) {
            result(VerificationKind.Verify)
        }

        release.complete(Unit)
        assertThat(first.await()).isEqualTo(result(VerificationKind.Verify))
        assertThat(second.await()).isEqualTo(result(VerificationKind.Verify))
    }

    @Test
    suspend fun `a running request is never superseded`() {
        val running = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val older = launch(VerificationKind.Verify, documentUri, 1) {
            running.complete(Unit)
            release.await()
            result(VerificationKind.Verify)
        }
        running.await()
        val newer = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }

        release.complete(Unit)
        assertThat(older.await()).isEqualTo(result(VerificationKind.Verify))
        assertThat(newer.await()).isEqualTo(result(VerificationKind.Verify))
    }

    @Test
    suspend fun `a verify drops the queued validation that names the case`() {
        val release = occupyGate()
        val validation = launch(VerificationKind.Validate, documentUri, 1) {
            result(VerificationKind.Validate)
        }
        val verification = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }

        assertSuperseded(VerificationKind.Validate, validation.await())
        release.complete(Unit)
        assertThat(verification.await()).isEqualTo(result(VerificationKind.Verify))
    }

    @Test
    suspend fun `a verify drops the queued validation of the witness its case left`() {
        val witnessResult = VerificationCaseResult(VerificationStatus.FAILED, null, "smart", null, witnessUri, null, null)
        launch(VerificationKind.Verify, documentUri, 1) {
            witnessResult
        }.await()
        val release = occupyGate()
        val validation = launch(VerificationKind.Validate, witnessUri, 0) {
            result(VerificationKind.Validate)
        }
        val otherCase = launch(VerificationKind.Verify, documentUri, 2) {
            result(VerificationKind.Verify)
        }
        val verification = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }

        assertSuperseded(VerificationKind.Validate, validation.await())
        release.complete(Unit)
        assertThat(otherCase.await()).isEqualTo(result(VerificationKind.Verify))
        assertThat(verification.await()).isEqualTo(result(VerificationKind.Verify))
    }

    @Test
    suspend fun `a validation does not drop a queued verify`() {
        val release = occupyGate()
        val verification = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }
        val validation = launch(VerificationKind.Validate, documentUri, 1) {
            result(VerificationKind.Validate)
        }

        release.complete(Unit)
        assertThat(verification.await()).isEqualTo(result(VerificationKind.Verify))
        assertThat(validation.await()).isEqualTo(result(VerificationKind.Validate))
    }

    @Test
    suspend fun `a request naming a file outside the workspace is refused without the server's path`() {
        val result = launch(VerificationKind.Validate, documentUri, 1) {
            throw WorkspaceUriException("uri escapes workspace: file:///srv/sessions/session/../../etc/passwd")
        }.await() as WitnessValidationResult

        assertThat(result.status()).isEqualTo(WitnessValidationStatus.ERRORED)
        assertThat(result.message()).isEqualTo("The request names a file outside the workspace")
    }

    @Test
    suspend fun `a finished verification records the time of each phase by backend`() {
        val metrics = VerificationMetrics(
            totalDuration = 100.milliseconds,
            backend = BackendMetrics(
                preparationDuration = 20.milliseconds,
                verificationDuration = 50.milliseconds,
                backAnnotationDuration = 20.milliseconds,
            ),
            verifier = VerifierMetrics(
                compilationDuration = 10.milliseconds,
                compilation = CompilationMetrics(
                    createDuration = 1.milliseconds,
                    instantiationDuration = 2.milliseconds,
                    patternsDuration = 5.milliseconds,
                    inliningDuration = 3.milliseconds,
                    flatteningDuration = 4.milliseconds,
                ),
            ),
        )
        val result = VerificationCaseResult(VerificationStatus.PASSED, null, "smart", fakeVerificationReport(VerificationVerdict.Passed, "theta", ReportKind.Run, metrics), null, null, null)

        launch(VerificationKind.Verify, documentUri, 1) {
            result
        }.await()

        val phaseMilliseconds = { phase: String ->
            registry.get("semantifyr.live.verification.phase")
                .tags("kind", "verify", "backend", "theta", "phase", phase)
                .timer()
                .totalTime(TimeUnit.MILLISECONDS)
        }
        assertThat(phaseMilliseconds("instantiation")).isEqualTo(2.0)
        assertThat(phaseMilliseconds("patterns")).isEqualTo(5.0)
        assertThat(phaseMilliseconds("flattening")).isEqualTo(4.0)
        assertThat(phaseMilliseconds("preparation")).isEqualTo(20.0)
        assertThat(phaseMilliseconds("backend")).isEqualTo(50.0)
        assertThat(phaseMilliseconds("back_annotation")).isEqualTo(20.0)
    }

    @Test
    suspend fun `a timed out verification records no phases`() {
        launch(VerificationKind.Verify, documentUri, 1) {
            VerificationCaseResult.timedOut("timeout", "smart")
        }.await()

        assertThat(registry.find("semantifyr.live.verification.phase").timers()).isEmpty()
    }

    @Test
    fun `a new manager counts no refusal of either kind`() {
        for (kind in VerificationKind.entries) {
            assertThat(registry.get("semantifyr.live.verifications.rejected").tag("kind", kind.name.lowercase()).counter().count()).isZero()
        }
    }

    @Test
    suspend fun `a request beyond the pending cap is refused with an error and counted`() {
        manager = managerOf(VerificationConfig(concurrency = 1, maxPendingPerSession = 2))
        val release = occupyGate()
        val queued = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }
        val runs = AtomicInteger()
        val refused = launch(VerificationKind.Verify, documentUri, 2) {
            runs.incrementAndGet()
            result(VerificationKind.Verify)
        }.await() as VerificationCaseResult

        assertThat(refused.status()).isEqualTo(VerificationStatus.ERRORED)
        assertThat(registry.get("semantifyr.live.verifications.rejected").tag("kind", "verify").counter().count()).isEqualTo(1.0)
        release.complete(Unit)
        assertThat(queued.await()).isEqualTo(result(VerificationKind.Verify))
        assertThat(runs.get()).isZero()
    }

    @Test
    suspend fun `a superseding request is admitted at the cap`() {
        manager = managerOf(VerificationConfig(concurrency = 1, maxPendingPerSession = 2))
        val release = occupyGate()
        val older = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }
        val newer = launch(VerificationKind.Verify, documentUri, 1) {
            result(VerificationKind.Verify)
        }

        assertSuperseded(VerificationKind.Verify, older.await())
        release.complete(Unit)
        assertThat(newer.await()).isEqualTo(result(VerificationKind.Verify))
    }

    @Test
    suspend fun `more cases than permits each get their own result and the surplus waits for a permit`() {
        manager = managerOf(VerificationConfig(concurrency = 2))
        val running = AtomicInteger()
        val twoRunning = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val futures = (1..3).associateWith { line ->
            launch(VerificationKind.Verify, documentUri, line) {
                running.incrementAndGet()
                if (running.get() == 2) {
                    twoRunning.complete(Unit)
                }
                release.await()
                resultOfLine(line)
            }
        }
        twoRunning.await()

        assertThat(
            manager.active().map {
                it.state
            },
        ).containsExactlyInAnyOrder(VerificationState.Running, VerificationState.Running, VerificationState.Queued)
        release.complete(Unit)
        for ((line, future) in futures) {
            assertThat(future.await()).isEqualTo(resultOfLine(line))
        }
    }

    private fun resultOfLine(line: Int): VerificationCaseResult {
        return VerificationCaseResult(VerificationStatus.PASSED, "the case on line $line", "smart", null, null, null, null)
    }
}
