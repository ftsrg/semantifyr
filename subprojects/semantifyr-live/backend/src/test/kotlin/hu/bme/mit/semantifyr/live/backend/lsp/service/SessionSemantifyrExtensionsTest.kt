/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.service

import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.lsp.document.SessionDocumentManager
import hu.bme.mit.semantifyr.live.backend.lsp.language.LanguageServices
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionInfoBuilder
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionRunContext
import hu.bme.mit.semantifyr.live.backend.lsp.session.withSessionScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.future.await
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.service.OperationCanceledManager
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.seconds

class SessionSemantifyrExtensionsTest {

    private val libraries = LibraryDocuments(emptyList(), listOf("file:///workspace/Library/Statecharts.semantifyr"))

    private val librariesWithModel = LibraryDocuments(emptyList(), libraries.semantic + "file:///workspace/snippet.semantifyr")

    @Volatile
    private var listed = libraries

    private val sessionRunContext = SessionRunContext()

    private val requestManager = SessionRequestManager(
        sessionRunContext,
        WorkDispatcherHolder(BackendConfig()),
        mock<LanguageServices> {
            on { operationCanceledManager } doReturn OperationCanceledManager()
        },
        mock<SessionLanguageServerAccessFactory>(),
    )

    private val extensions = SessionSemantifyrExtensions(
        mock<SessionInfoBuilder>(),
        mock<SessionDocumentManager> {
            on { libraryDocuments() } doAnswer {
                listed
            }
        },
        requestManager,
    )

    private val modelIsHalfOpen = CountDownLatch(1)

    private val openMayFinish = CountDownLatch(1)

    @AfterEach
    fun releaseWork() {
        openMayFinish.countDown()
        sessionRunContext.coroutineScope.cancel()
    }

    @Test
    suspend fun `the library listing waits for a document that is being opened`() {
        val documents = withTimeout(10.seconds) {
            withSessionScope {
                requestManager.runWrite(
                    mutation = {
                        listed = librariesWithModel
                        modelIsHalfOpen.countDown()
                        openMayFinish.await()
                        listed = libraries
                    },
                    validation = { _, _ ->
                    },
                )
                runInterruptible {
                    modelIsHalfOpen.await()
                }
                val listing = extensions.libraryDocuments()
                openMayFinish.countDown()
                listing.await()
            }
        }

        assertThat(documents).isEqualTo(libraries)
    }
}
