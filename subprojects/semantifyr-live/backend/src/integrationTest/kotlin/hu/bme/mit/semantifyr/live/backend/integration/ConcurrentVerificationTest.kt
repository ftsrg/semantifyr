/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.integration

import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseRequest
import hu.bme.mit.semantifyr.lang.ide.server.wire.VerificationCaseResult
import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.ServerConfig
import hu.bme.mit.semantifyr.live.backend.SessionManagerConfig
import hu.bme.mit.semantifyr.live.backend.VerificationConfig
import hu.bme.mit.semantifyr.live.backend.testing.LspWire
import hu.bme.mit.semantifyr.live.backend.testing.awaitPublishDiagnostics
import hu.bme.mit.semantifyr.live.backend.testing.awaitResponseFor
import hu.bme.mit.semantifyr.live.backend.testing.awaitResponsesFor
import hu.bme.mit.semantifyr.live.backend.testing.discoverCases
import hu.bme.mit.semantifyr.live.backend.testing.installSemantifyrApp
import hu.bme.mit.semantifyr.live.backend.testing.installSemantifyrLiveBackend
import hu.bme.mit.semantifyr.live.backend.testing.jsonClient
import hu.bme.mit.semantifyr.live.backend.testing.pickByLabelSuffix
import hu.bme.mit.semantifyr.live.backend.testing.resultAs
import hu.bme.mit.semantifyr.live.backend.testing.testInjector
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.portfolios.StandardPortfolioProvider
import hu.bme.mit.semantifyr.verifier.FakeBackend
import hu.bme.mit.semantifyr.verifier.FakeConfig
import hu.bme.mit.semantifyr.verifier.fakeMetadata
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.server.testing.testApplication
import io.ktor.websocket.Frame
import kotlinx.coroutines.CompletableDeferred
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

class ConcurrentVerificationTest {

    private val documentUri = "file:///workspace/concurrent.semantifyr"

    private val model = """
        package concurrent

        @VerificationCase
        class First {
            var x: int := 0

            redefine tran {
                x := 1
            }

            redefine prop {
                return AG x <= 1
            }
        }

        @VerificationCase
        class Second {
            var y: int := 0

            redefine tran {
                y := 2
            }

            redefine prop {
                return AG y <= 2
            }
        }
    """.trimIndent()

    private class WithFakePortfolio(
        fake: VerificationPortfolio,
    ) : PortfolioProvider {
        private val standard = StandardPortfolioProvider()

        override val portfolios = standard.portfolios + fake
        override val defaultPortfolio = standard.defaultPortfolio
    }

    @Test
    fun `two cases of one session in the backend at once each get the verdict and the report of their own model`(@TempDir temporaryDirectory: Path) = testApplication {
        val arrived = AtomicInteger()
        val bothArrived = CompletableDeferred<Unit>()
        val backend = FakeBackend("fake") { request ->
            if (arrived.incrementAndGet() == 2) {
                bothArrived.complete(Unit)
            }
            bothArrived.await()
            val verdict = if (request.inlinedOxsts.variables.single().name.endsWith("x")) {
                VerificationVerdict.Passed
            } else {
                VerificationVerdict.Failed
            }
            BackendVerificationResult(verdict = verdict, metadata = fakeMetadata("fake"))
        }
        val portfolio = SingleBackendPortfolio(backend, FakeConfig("fake"))
        val config = BackendConfig(
            server = ServerConfig(wsHandshakesPerPeriod = 10_000),
            sessionManager = SessionManagerConfig(rootWorkDirectory = temporaryDirectory.toString()),
            verification = VerificationConfig(concurrency = 2),
        )
        installSemantifyrApp(webSockets = true) {
            installSemantifyrLiveBackend(
                testInjector(config) {
                    bind(PortfolioProvider::class.java).toInstance(WithFakePortfolio(portfolio))
                },
            )
        }

        jsonClient(webSockets = true).webSocket("/ws/lsp/oxsts") {
            send(Frame.Text(LspWire.initializeRequest()))
            awaitResponseFor(id = 1)
            send(Frame.Text(LspWire.initializedNotification()))
            send(Frame.Text(LspWire.didOpenNotification(uri = documentUri, languageId = "oxsts", text = model)))
            awaitPublishDiagnostics(documentUri)
            val cases = discoverCases(id = 2, command = "oxsts.case.discover", documentUri = documentUri, flavor = "oxsts")
            val requestIds = mapOf(
                "First" to 10,
                "Second" to 11,
            )
            for ((name, requestId) in requestIds) {
                val request = VerificationCaseRequest(documentUri, cases.pickByLabelSuffix(name).location().range, portfolio.id)
                send(Frame.Text(LspWire.executeCommandRequest(id = requestId, command = "oxsts.case.verify", arguments = listOf(request))))
            }
            val responses = awaitResponsesFor(requestIds.values.toSet())

            val expectedStatuses = mapOf(
                "First" to "passed",
                "Second" to "failed",
            )
            for ((name, requestId) in requestIds) {
                val result = responses.getValue(requestId).resultAs(VerificationCaseResult::class.java)
                assertThat(result.outcomeStatus()).describedAs("$name: $result").isEqualTo(expectedStatuses[name])
                assertThat(result.report().verificationCase).isEqualTo("concurrent::$name")
            }
        }
    }
}
