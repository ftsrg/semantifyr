/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.session

import com.google.gson.JsonElement
import hu.bme.mit.semantifyr.lang.ide.server.commands.CommandGson
import hu.bme.mit.semantifyr.lang.ide.server.wire.LocatedError
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseRequest
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult
import hu.bme.mit.semantifyr.lang.ide.server.wire.WitnessValidationRequest
import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.FlavorRegistry
import hu.bme.mit.semantifyr.live.backend.exceptions.SyntaxErrorException
import hu.bme.mit.semantifyr.live.backend.exceptions.WorkspaceUriException
import hu.bme.mit.semantifyr.live.backend.lsp.document.SessionDocument
import hu.bme.mit.semantifyr.live.backend.lsp.document.SessionDocumentManager
import hu.bme.mit.semantifyr.live.backend.lsp.language.LanguageServices
import hu.bme.mit.semantifyr.live.backend.lsp.language.LiveOxstsLanguageSetup
import hu.bme.mit.semantifyr.live.backend.lsp.service.SessionLanguageServerAccessFactory
import hu.bme.mit.semantifyr.live.backend.lsp.service.SessionRequestManager
import hu.bme.mit.semantifyr.live.backend.lsp.service.WorkDispatcherHolder
import hu.bme.mit.semantifyr.live.backend.testing.emptyGlobalsModule
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.lsp4j.ExecuteCommandParams
import org.eclipse.xtext.ide.server.commands.IExecutableCommandService
import org.eclipse.xtext.service.OperationCanceledManager
import org.eclipse.xtext.util.CancelIndicator
import org.eclipse.xtext.xbase.lib.Functions
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.seconds

class LiveVerificationExecutorTest {

    private companion object {
        const val MODEL_URI = "file:///workspace/snippet.semantifyr"

        val languageServices by lazy {
            LiveOxstsLanguageSetup(emptyGlobalsModule())
                .createInjectorAndDoEMFRegistration()
                .getInstance(LanguageServices::class.java)
        }
    }

    private val executor = LiveVerificationExecutor()

    private val sessionRunContext = SessionRunContext()

    private val queuedOpenMayRun = CountDownLatch(1)

    @AfterEach
    fun releaseWork() {
        queuedOpenMayRun.countDown()
        sessionRunContext.coroutineScope.cancel()
    }

    private class Fixture(rawResult: Any?) {
        val documents = mock<SessionDocumentManager>()
        val requestManager = mock<SessionRequestManager> {
            on { executeVerification(any()) } doReturn CompletableFuture.completedFuture(rawResult)
            on { runRead<Any?>(any()) } doAnswer {
                @Suppress("UNCHECKED_CAST")
                val read = it.arguments[0] as Functions.Function1<CancelIndicator, Any?>
                CompletableFuture.completedFuture(read.apply(CancelIndicator.NullImpl))
            }
        }

        fun runWritesInline() {
            whenever(requestManager.runWrite<Any?>(any(), any())) doAnswer {
                @Suppress("UNCHECKED_CAST")
                val mutation = it.arguments[0] as () -> Any?

                @Suppress("UNCHECKED_CAST")
                val validation = it.arguments[1] as (CancelIndicator, Any?) -> Unit
                val result = mutation()
                validation(CancelIndicator.NullImpl, result)
                CompletableFuture.completedFuture(result)
            }
        }
    }

    private fun sessionDocumentsIn(workingDirectory: Path): SessionDocumentManager {
        val sessionContext = SessionContext(
            sessionId = "test-session",
            remoteIp = "127.0.0.1",
            flavor = FlavorRegistry.flavors.first(),
            kind = SessionKind.Full,
            languageId = "oxsts",
            workingDirectoryPath = workingDirectory,
            webSocketSession = mock<WebSocketSession>(),
        )
        return SessionDocumentManager(languageServices, sessionContext)
    }

    private fun sessionRequestManager(): SessionRequestManager {
        return SessionRequestManager(
            sessionRunContext,
            WorkDispatcherHolder(BackendConfig()),
            mock<LanguageServices> {
                on { operationCanceledManager } doReturn OperationCanceledManager()
                on { commandService } doReturn mock<IExecutableCommandService>()
            },
            mock<SessionLanguageServerAccessFactory> {
                on { create(any()) } doReturn mock()
            },
        )
    }

    private fun queueOpen(
        requestManager: SessionRequestManager,
        documents: SessionDocumentManager,
        text: String,
    ) {
        requestManager.runWrite(
            mutation = {
                queuedOpenMayRun.await()
                documents.openByClient(MODEL_URI, text)
            },
            validation = { _, _ ->
            },
        )
    }

    private fun verifyCommandWithoutArguments(): ExecuteCommandParams {
        return ExecuteCommandParams("oxsts.case.verify", emptyList())
    }

    private fun verifyCommandOn(uri: String): ExecuteCommandParams {
        return ExecuteCommandParams(
            "oxsts.case.verify",
            listOf<Any>(CommandGson.INSTANCE.toJsonTree(VerificationCaseRequest(uri, null, null))),
        )
    }

    @Test
    fun `a non-verification-result is returned unchanged`() = runTest {
        val fixture = Fixture("plain-result")
        assertThat(executor.execute(fixture.requestManager, fixture.documents, verifyCommandWithoutArguments())).isEqualTo("plain-result")
    }

    @Test
    fun `a result without a trace is returned unchanged`() = runTest {
        val raw = VerificationCaseResult("passed", "ok", "smart", null, null, null, null)
        val fixture = Fixture(raw)
        assertThat(executor.execute(fixture.requestManager, fixture.documents, verifyCommandWithoutArguments())).isEqualTo(raw)
    }

    @Test
    fun `a witness URI and a trace URI inside the workspace are rewritten to the client's`() = runTest {
        val witnessUri = "file:///abs/sessions/x/.artifacts/Case/witness.semantifyr"
        val traceUri = "file:///abs/sessions/x/.artifacts/Case/trace.get"
        val errors = listOf(LocatedError("exhibits two states", "snippet.semantifyr:12", "semantifyr::sysml::model::Lamp::behavior"))
        val raw = VerificationCaseResult(
            "failed",
            "counterexample",
            "smart",
            null,
            witnessUri,
            traceUri,
            errors,
        )
        val fixture = Fixture(raw)
        whenever(fixture.documents.toClientUri(witnessUri)).thenReturn("file:///workspace/.artifacts/Case/witness.semantifyr")
        whenever(fixture.documents.toClientUri(traceUri)).thenReturn("file:///workspace/.artifacts/Case/trace.get")

        val result = executor.execute(fixture.requestManager, fixture.documents, verifyCommandWithoutArguments()) as VerificationCaseResult
        assertThat(result.status()).isEqualTo("failed")
        assertThat(result.witnessUri()).isEqualTo("file:///workspace/.artifacts/Case/witness.semantifyr")
        assertThat(result.traceUri()).isEqualTo("file:///workspace/.artifacts/Case/trace.get")
        assertThat(result.errors()).isEqualTo(errors)
    }

    @Test
    fun `the witness a validation by case is given reaches the language server at its server URI`() = runTest {
        val fixture = Fixture("ignored")
        val clientWitnessUri = "file:///workspace/.artifacts/Case/witness.semantifyr"
        val serverWitnessUri = "file:///abs/sessions/x/.artifacts/Case/witness.semantifyr"
        whenever(fixture.documents.workspaceUriOf(clientWitnessUri)).thenReturn(serverWitnessUri)
        val request = WitnessValidationRequest("file:///workspace/snippet.gamma", null, "smart", clientWitnessUri)

        executor.execute(fixture.requestManager, fixture.documents, ExecuteCommandParams("gamma.witness.validate", listOf<Any>(CommandGson.INSTANCE.toJsonTree(request))))

        val forwarded = argumentCaptor<ExecuteCommandParams>()
        verify(fixture.requestManager).executeVerification(forwarded.capture())
        val forwardedRequest = CommandGson.INSTANCE.fromJson(forwarded.firstValue.arguments.single() as JsonElement, WitnessValidationRequest::class.java)
        assertThat(forwardedRequest).isEqualTo(WitnessValidationRequest("file:///workspace/snippet.gamma", null, "smart", serverWitnessUri))
    }

    @Test
    fun `a validation naming a witness outside the workspace never reaches the language server`() = runTest {
        val fixture = Fixture("ignored")
        val outsideUri = "file:///etc/passwd"
        whenever(fixture.documents.workspaceUriOf(outsideUri)).thenThrow(WorkspaceUriException("uri escapes workspace"))
        val request = WitnessValidationRequest("file:///workspace/snippet.gamma", null, "smart", outsideUri)

        assertThrows<WorkspaceUriException> {
            executor.execute(fixture.requestManager, fixture.documents, ExecuteCommandParams("gamma.witness.validate", listOf<Any>(CommandGson.INSTANCE.toJsonTree(request))))
        }
        verify(fixture.requestManager, never()).executeVerification(any())
    }

    @Test
    fun `an on-disk-but-untracked target document is pre-opened before the command runs`() = runTest {
        val fixture = Fixture("ignored").apply {
            runWritesInline()
        }
        val uri = "file:///workspace/.artifacts/Case/witness.semantifyr"
        whenever(fixture.documents.find(uri)).thenReturn(null)
        whenever(fixture.documents.existsOnDisk(uri)).thenReturn(true)
        whenever(fixture.documents.openExistingByClient(uri)).thenReturn(mock<SessionDocument>())

        executor.execute(fixture.requestManager, fixture.documents, verifyCommandOn(uri))

        verify(fixture.documents).openExistingByClient(uri)
    }

    @Test
    suspend fun `a verification asked while its document's open is queued keeps the opened text instead of the file`(@TempDir temporaryDirectory: Path) {
        Files.writeString(temporaryDirectory.resolve("snippet.semantifyr"), "package disk")
        val documents = sessionDocumentsIn(temporaryDirectory)
        val requestManager = sessionRequestManager()

        withTimeout(10.seconds) {
            withSessionScope {
                coroutineScope {
                    queueOpen(requestManager, documents, "package edited")
                    val verification = async(start = CoroutineStart.UNDISPATCHED) {
                        executor.execute(requestManager, documents, verifyCommandOn(MODEL_URI))
                    }
                    queuedOpenMayRun.countDown()
                    verification.await()
                }
            }
        }

        assertThat(documents.find(MODEL_URI)?.text()).isEqualTo("package edited")
    }

    @Test
    suspend fun `a verification asked while a queued open replaces its document checks the new text for syntax errors`(@TempDir temporaryDirectory: Path) {
        val documents = sessionDocumentsIn(temporaryDirectory)
        documents.openByClient(MODEL_URI, "package valid")
        val requestManager = sessionRequestManager()

        withTimeout(10.seconds) {
            withSessionScope {
                coroutineScope {
                    queueOpen(requestManager, documents, "package broken {")
                    val verification = async(start = CoroutineStart.UNDISPATCHED) {
                        assertThrows<SyntaxErrorException> {
                            executor.execute(requestManager, documents, verifyCommandOn(MODEL_URI))
                        }
                    }
                    queuedOpenMayRun.countDown()
                    verification.await()
                }
            }
        }
    }
}
