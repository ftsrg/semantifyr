/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.service

import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.FlavorRegistry
import hu.bme.mit.semantifyr.live.backend.lsp.document.SessionDocumentManager
import hu.bme.mit.semantifyr.live.backend.lsp.language.LanguageServices
import hu.bme.mit.semantifyr.live.backend.lsp.language.LiveOxstsLanguageSetup
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionContext
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionKind
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionRunContext
import hu.bme.mit.semantifyr.live.backend.lsp.session.withSessionScope
import hu.bme.mit.semantifyr.live.backend.testing.emptyGlobalsModule
import io.ktor.websocket.WebSocketSession
import kotlinx.coroutines.cancel
import kotlinx.coroutines.future.await
import kotlinx.coroutines.withTimeout
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.kotlin.mock
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.seconds

class SessionSemantifyrExtensionsTest {

    private companion object {
        const val MODEL_URI = "file:///workspace/snippet.semantifyr"

        val languageServices by lazy {
            LiveOxstsLanguageSetup(emptyGlobalsModule())
                .createInjectorAndDoEMFRegistration()
                .getInstance(LanguageServices::class.java)
        }
    }

    private val sessionRunContext = SessionRunContext()

    private val openMayStart = CountDownLatch(1)

    @AfterEach
    fun releaseWork() {
        openMayStart.countDown()
        sessionRunContext.coroutineScope.cancel()
    }

    @Test
    suspend fun `a library listing asked while the model opens is answered after the open and does not name the model`(@TempDir temporaryDirectory: Path) {
        val documentManager = SessionDocumentManager(
            languageServices,
            SessionContext(
                sessionId = "test-session",
                remoteIp = "127.0.0.1",
                flavor = FlavorRegistry.flavors.first(),
                kind = SessionKind.Full,
                languageId = "oxsts",
                workingDirectoryPath = temporaryDirectory,
                webSocketSession = mock<WebSocketSession>(),
            ),
        )
        val requestManager = SessionRequestManager(
            sessionRunContext,
            WorkDispatcherHolder(BackendConfig()),
            languageServices,
            mock<SessionLanguageServerAccessFactory>(),
        )
        val extensions = SessionSemantifyrExtensions(mock(), documentManager, requestManager)

        withTimeout(10.seconds) {
            withSessionScope {
                val opening = requestManager.runWrite(
                    mutation = {
                        openMayStart.await()
                        documentManager.openByClient(MODEL_URI, "package snippet")
                    },
                    validation = { _, _ ->
                    },
                )
                val listing = extensions.libraryDocuments()
                assertThat(listing).isNotDone()
                openMayStart.countDown()
                opening.await()
                assertThat(listing.await().semantic).doesNotContain(MODEL_URI)
            }
        }
    }
}
