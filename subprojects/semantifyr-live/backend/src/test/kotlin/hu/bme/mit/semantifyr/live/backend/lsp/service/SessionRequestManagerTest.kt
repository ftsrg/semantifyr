/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.service

import hu.bme.mit.semantifyr.live.backend.lsp.document.SessionDocumentManager
import hu.bme.mit.semantifyr.live.backend.lsp.language.LanguageServices
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionRunContext
import hu.bme.mit.semantifyr.live.backend.lsp.session.withSessionScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.lsp4j.ExecuteCommandParams
import org.eclipse.xtext.ide.server.commands.IExecutableCommandService
import org.eclipse.xtext.service.OperationCanceledManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.util.Collections
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Duration.Companion.seconds

class SessionRequestManagerTest {

    private val sessionRunContext = SessionRunContext()

    private val verificationsMayFinish = CountDownLatch(1)

    private val runningVerifications = CountDownLatch(VERIFICATION_PARALLELISM)

    private val commandSteps = Collections.synchronizedList(mutableListOf<String>())

    private val blockingCommandService = mock<IExecutableCommandService> {
        on { execute(any(), any(), any()) } doAnswer {
            runningVerifications.countDown()
            verificationsMayFinish.await()
            commandSteps += "command"
            null
        }
    }

    private val access = mock<SessionLanguageServerAccess>()

    private val requestManager = SessionRequestManager(
        sessionRunContext,
        WorkDispatchers(LANGUAGE_PARALLELISM, VERIFICATION_PARALLELISM),
        mock<LanguageServices> {
            on { operationCanceledManager } doReturn OperationCanceledManager()
            on { commandService } doReturn blockingCommandService
        },
        mock<SessionLanguageServerAccessFactory> {
            on { create(any()) } doReturn access
        },
        mock<SessionDocumentManager> {
            on { flushAllToDisk() } doAnswer {
                commandSteps += "flush"
            }
        },
    )

    private val events = Collections.synchronizedList(mutableListOf<String>())

    private val firstWriteMayFinish = CountDownLatch(1)

    @AfterEach
    fun releaseWork() {
        firstWriteMayFinish.countDown()
        verificationsMayFinish.countDown()
        sessionRunContext.coroutineScope.cancel()
    }

    private fun blockedWrite(name: String): CompletableFuture<Unit> {
        return requestManager.runWrite(
            mutation = {
                firstWriteMayFinish.await()
                events += "$name mutation"
            },
            validation = { _, _ ->
                events += "$name validation"
            },
        )
    }

    @Test
    suspend fun `a read runs after the pending write`() {
        withTimeout(10.seconds) {
            withSessionScope {
                val write = blockedWrite("write")
                val read = requestManager.runRead {
                    events += "read"
                }
                firstWriteMayFinish.countDown()
                write.await()
                read.await()
            }
        }

        assertThat(events).containsExactly(
            "write mutation",
            "write validation",
            "read",
        )
    }

    @Test
    suspend fun `a newer write skips the pending write's validation and keeps its mutation`() {
        withTimeout(10.seconds) {
            withSessionScope {
                val older = blockedWrite("older")
                val newer = requestManager.runWrite(
                    mutation = {
                        events += "newer mutation"
                    },
                    validation = { _, _ ->
                        events += "newer validation"
                    },
                )
                firstWriteMayFinish.countDown()
                older.await()
                newer.await()
            }
        }

        assertThat(events).containsExactly(
            "older mutation",
            "newer mutation",
            "newer validation",
        )
    }

    @Test
    suspend fun `a command runs after the session's documents are written to disk`() {
        verificationsMayFinish.countDown()
        withTimeout(10.seconds) {
            withSessionScope {
                requestManager.executeCommand(ExecuteCommandParams("oxsts.case.discover", emptyList())).await()
                requestManager.executeVerification(ExecuteCommandParams("oxsts.case.verify", emptyList())).await()
            }
        }

        assertThat(commandSteps).containsExactly(
            "flush",
            "command",
            "flush",
            "command",
        )
    }

    @Test
    suspend fun `a burst of reads and writes runs no more language work at once than the language bound`() {
        val running = AtomicInteger()
        val mostRunning = AtomicInteger()
        val work = {
            mostRunning.accumulateAndGet(running.incrementAndGet(), ::maxOf)
            Thread.sleep(20)
            running.decrementAndGet()
        }
        withTimeout(10.seconds) {
            withSessionScope {
                val requests = (0..<32).map {
                    if (it % 8 == 0) {
                        requestManager.runWrite(
                            mutation = work,
                            validation = { _, _ ->
                            },
                        )
                    } else {
                        requestManager.runRead {
                            work()
                        }
                    }
                }
                for (request in requests) {
                    request.await()
                }
            }
        }

        assertThat(mostRunning.get()).isEqualTo(LANGUAGE_PARALLELISM)
    }

    @Test
    suspend fun `a read is answered while every verification slot is taken`() {
        withTimeout(10.seconds) {
            withSessionScope {
                val verifications = (0..<VERIFICATION_PARALLELISM).map {
                    requestManager.executeVerification(ExecuteCommandParams("oxsts.case.verify", emptyList()))
                }
                runInterruptible {
                    runningVerifications.await()
                }
                requestManager.runRead {
                    events += "read"
                }.await()
                assertThat(verifications).noneMatch {
                    it.isDone
                }
            }
        }

        assertThat(events).containsExactly("read")
    }

    private companion object {
        const val LANGUAGE_PARALLELISM = 2
        const val VERIFICATION_PARALLELISM = LANGUAGE_PARALLELISM
    }
}
