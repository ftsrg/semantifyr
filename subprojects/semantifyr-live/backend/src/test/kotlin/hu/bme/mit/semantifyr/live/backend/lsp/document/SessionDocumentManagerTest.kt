/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.document

import hu.bme.mit.semantifyr.live.backend.FlavorRegistry
import hu.bme.mit.semantifyr.live.backend.exceptions.WorkspaceUriException
import hu.bme.mit.semantifyr.live.backend.lsp.language.LanguageServices
import hu.bme.mit.semantifyr.live.backend.lsp.language.LiveOxstsLanguageSetup
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionContext
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionKind
import hu.bme.mit.semantifyr.live.backend.testing.emptyGlobalsModule
import io.ktor.websocket.WebSocketSession
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.eclipse.emf.common.util.URI
import org.eclipse.lsp4j.DiagnosticSeverity
import org.eclipse.lsp4j.Position
import org.eclipse.lsp4j.PublishDiagnosticsParams
import org.eclipse.lsp4j.Range
import org.eclipse.lsp4j.services.LanguageClient
import org.eclipse.xtext.resource.DerivedStateAwareResource
import org.eclipse.xtext.util.CancelIndicator
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import java.nio.file.Files
import java.nio.file.Path

class SessionDocumentManagerTest {

    private companion object {
        val languageServices by lazy {
            LiveOxstsLanguageSetup(emptyGlobalsModule())
                .createInjectorAndDoEMFRegistration()
                .getInstance(LanguageServices::class.java)
        }
    }

    private fun buildManager(workingDirectory: Path): SessionDocumentManager {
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

    @Test
    fun `openByClient writes nothing to disk on open`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        manager.openByClient("file:///workspace/snippet.semantifyr", "package x")
        val onDisk = temporaryDirectory.resolve("snippet.semantifyr")
        assertThat(Files.exists(onDisk)).isFalse()
    }

    @Test
    fun `openByClient stores by server URI, findByClient and findByServer agree`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val opened = manager.openByClient("file:///workspace/a.semantifyr", "package x")
        val serverUri = temporaryDirectory.resolve("a.semantifyr").toUri().toString()
        assertThat(manager.findByClient("file:///workspace/a.semantifyr")).isSameAs(opened)
        assertThat(manager.findByServer(serverUri)).isSameAs(opened)
    }

    @Test
    fun `find accepts either client or server URI form`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val opened = manager.openByClient("file:///workspace/b.semantifyr", "package x")
        val serverUri = temporaryDirectory.resolve("b.semantifyr").toUri().toString()
        assertThat(manager.find("file:///workspace/b.semantifyr")).isSameAs(opened)
        assertThat(manager.find(serverUri)).isSameAs(opened)
    }

    @Test
    fun `closeByClient removes the document and returns true`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        manager.openByClient("file:///workspace/c.semantifyr", "package x")
        assertThat(manager.closeByClient("file:///workspace/c.semantifyr")).isTrue()
        assertThat(manager.findByClient("file:///workspace/c.semantifyr")).isNull()
    }

    @Test
    fun `closeByClient returns false for an unknown URI`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        assertThat(manager.closeByClient("file:///workspace/missing.semantifyr")).isFalse()
    }

    @Test
    fun `openByServer rejects URIs outside the workspace`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        assertThatThrownBy {
            manager.openByServer("file:///etc/passwd", "evil")
        }.isInstanceOf(WorkspaceUriException::class.java)
            .hasMessageContaining("escapes workspace")
    }

    @Test
    fun `openByServer rejects non-file URIs`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        assertThatThrownBy {
            manager.openByServer("http://example.com/a.semantifyr", "x")
        }.isInstanceOf(WorkspaceUriException::class.java)
            .hasMessageContaining("non-file uri")
    }

    @Test
    fun `a client URI in the workspace names its file in the session's directory`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        assertThat(manager.workspaceUriOf("file:///workspace/.artifacts/Case/witness.semantifyr"))
            .isEqualTo(temporaryDirectory.resolve(".artifacts/Case/witness.semantifyr").toUri().toString())
    }

    @Test
    fun `a client URI outside the workspace names no file`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        for (outside in listOf(
            "file:///etc/passwd",
            "file:///workspace/../../etc/passwd",
            "file:///workspace/.artifacts/../../escaped.semantifyr",
        )) {
            assertThatThrownBy {
                manager.workspaceUriOf(outside)
            }.describedAs(outside).isInstanceOf(WorkspaceUriException::class.java)
        }
    }

    @Test
    fun `serverToClient rewrites the workspace prefix`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val serverUri = temporaryDirectory.resolve("snippet.semantifyr").toUri().toString()
        assertThat(manager.serverToClient(serverUri)).isEqualTo("file:///workspace/snippet.semantifyr")
    }

    @Test
    fun `openExistingByServer reads the file from disk and does not change it`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val target = temporaryDirectory.resolve("witness.semantifyr")
        Files.writeString(target, "package preexisting")
        val serverUri = target.toUri().toString()

        val document = manager.openExistingByServer(serverUri)
        assertThat(document.uri).isEqualTo(serverUri)
        assertThat(Files.readString(target)).isEqualTo("package preexisting")
    }

    @Test
    fun `openExistingByServer fails if the file does not exist`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val serverUri = temporaryDirectory.resolve("ghost.semantifyr").toUri().toString()
        assertThatThrownBy {
            manager.openExistingByServer(serverUri)
        }.isInstanceOf(IllegalArgumentException::class.java)
            .hasMessageContaining("does not exist")
    }

    @Test
    fun `toClientUri rewrites a workspace path uri to the workspace prefix`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val witnessPath = temporaryDirectory.resolve(".artifacts").resolve("Case").resolve("witness.semantifyr")
        assertThat(manager.toClientUri(witnessPath.toUri().toString()))
            .isEqualTo("file:///workspace/.artifacts/Case/witness.semantifyr")
    }

    @Test
    fun `toClientUri accepts the EMF single-slash file uri form`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val witnessPath = temporaryDirectory.resolve(".artifacts").resolve("Case").resolve("witness.semantifyr")
        val emfStyleUri = URI.createFileURI(witnessPath.toAbsolutePath().normalize().toString()).toString()
        assertThat(manager.toClientUri(emfStyleUri))
            .isEqualTo("file:///workspace/.artifacts/Case/witness.semantifyr")
    }

    @Test
    fun `toClientUri leaves uris outside the workspace untouched`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val outside = "file:///tmp/semantifyr-1234/Case/witness.semantifyr"
        assertThat(manager.toClientUri(outside)).isEqualTo(outside)
    }

    @Test
    fun `readDocumentText returns the in-memory text for an open document`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        manager.openByClient("file:///workspace/snippet.semantifyr", "package x")
        assertThat(manager.readDocumentText("file:///workspace/snippet.semantifyr")).isEqualTo("package x")
    }

    @Test
    fun `readDocumentText falls back to the on-disk content for a closed file`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val target = temporaryDirectory.resolve(".artifacts").resolve("Case").resolve("witness.semantifyr")
        Files.createDirectories(target.parent)
        Files.writeString(target, "package preexisting")
        assertThat(manager.readDocumentText("file:///workspace/.artifacts/Case/witness.semantifyr"))
            .isEqualTo("package preexisting")
    }

    @Test
    fun `readDocumentText returns null for a missing file`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        assertThat(manager.readDocumentText("file:///workspace/ghost.semantifyr")).isNull()
    }

    @Test
    fun `validation publishes each issue under the client uri with a zero-based range, its severity and its code`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(temporaryDirectory)
        val model = """
            package test

            class Counter {
                var count: int := 0
                var limit: Missing

                redefine tran {
                    if (1 < 2) {
                        count := 1
                    }
                }
            }
        """.trimIndent()
        manager.openByClient("file:///workspace/snippet.semantifyr", model)
        val published = mutableListOf<PublishDiagnosticsParams>()
        val client = mock<LanguageClient> {
            on { publishDiagnostics(any()) } doAnswer {
                published += it.getArgument<PublishDiagnosticsParams>(0)
                Unit
            }
        }

        manager.validateAll(client, CancelIndicator.NullImpl)

        val diagnostics = published.single().also {
            assertThat(it.uri).isEqualTo("file:///workspace/snippet.semantifyr")
        }.diagnostics
        assertThat(diagnostics).allSatisfy {
            assertThat(it.source).isEqualTo("semantifyr")
        }
        val unresolved = diagnostics.single {
            it.code?.left == "org.eclipse.xtext.diagnostics.Diagnostic.Linking"
        }
        assertThat(unresolved.severity).isEqualTo(DiagnosticSeverity.Error)
        assertThat(unresolved.range).isEqualTo(Range(Position(4, 15), Position(4, 22)))
        val hint = diagnostics.single {
            it.code?.left == "OXSTS.COULD_BE_INLINE"
        }
        assertThat(hint.severity).isEqualTo(DiagnosticSeverity.Hint)
        assertThat(hint.range).isEqualTo(Range(Position(7, 8), Position(7, 10)))
    }

    @Test
    fun `toClientPaths names a plain path and a file URI of a message inside the workspace`(@TempDir temporaryDirectory: Path) {
        val manager = buildManager(Files.createDirectory(temporaryDirectory.resolve("with space")))
        val root = manager.workspaceRoot

        val rewritten = manager.toClientPaths("$root/snippet.oxsts does not validate, see ${root.toUri()}snippet.oxsts")

        assertThat(rewritten).isEqualTo("/workspace/snippet.oxsts does not validate, see file:///workspace/snippet.oxsts")
    }

    @Test
    fun `the library documents are the loaded libraries of the workspace, not its open documents`(@TempDir temporaryDirectory: Path) {
        val library = Files.createDirectories(temporaryDirectory.resolve("Library/Nested"))
        Files.writeString(library.resolve("Ports.semantifyr"), "package ports")
        Files.writeString(temporaryDirectory.resolve("Library/Statecharts.semantifyr"), "package statecharts")
        val manager = buildManager(temporaryDirectory)
        manager.loadBuiltinLibrary()
        manager.loadLibraryDirectory(temporaryDirectory.resolve("Library"))
        manager.openByClient("file:///workspace/snippet.semantifyr", "package snippet")

        val documents = manager.libraryDocuments()

        assertThat(documents.builtin).contains("file:///workspace/.semantifyr/builtin/standard.semantifyr")
        assertThat(documents.semantic).containsExactly(
            "file:///workspace/Library/Nested/Ports.semantifyr",
            "file:///workspace/Library/Statecharts.semantifyr",
        )
    }

    @Test
    fun `the libraries are loaded with their derived state installed before any read`(@TempDir temporaryDirectory: Path) {
        Files.writeString(Files.createDirectories(temporaryDirectory.resolve("Library")).resolve("Statecharts.semantifyr"), "package statecharts")
        val manager = buildManager(temporaryDirectory)

        manager.loadBuiltinLibrary()
        manager.loadLibraryDirectory(temporaryDirectory.resolve("Library"))

        val libraries = manager.libraryDocuments()
        assertThat(libraries.builtin + libraries.semantic).isNotEmpty.allSatisfy {
            assertThat((manager.findResourceByClient(it) as DerivedStateAwareResource).isFullyInitialized).isTrue()
        }
    }
}
