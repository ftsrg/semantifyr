/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.server

import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.PortfolioRegistry
import hu.bme.mit.semantifyr.live.backend.ServerConfig
import hu.bme.mit.semantifyr.live.backend.ServerStatus
import hu.bme.mit.semantifyr.live.backend.data.AdminConfigResponse
import hu.bme.mit.semantifyr.live.backend.data.AdminStatusResponse
import hu.bme.mit.semantifyr.live.backend.data.AdminWhoamiResponse
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionManager
import hu.bme.mit.semantifyr.live.backend.lsp.session.VerificationManager
import hu.bme.mit.semantifyr.live.backend.testing.handler
import hu.bme.mit.semantifyr.live.backend.testing.installSemantifyrApp
import hu.bme.mit.semantifyr.live.backend.testing.jsonClient
import hu.bme.mit.semantifyr.live.backend.testing.testInjector
import hu.bme.mit.semantifyr.portfolios.Portfolios
import io.ktor.client.call.body
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

private const val USER_HEADER = "X-Auth-Request-User"

class AdminHandlerTest {

    private val sessionManager = mock<SessionManager>()

    private val verificationManager = mock<VerificationManager>()

    private val serverStatus = ServerStatus().also {
        it.markStartNow()
    }

    private fun signedIn(user: String?): ProxyUserResolver {
        return mock {
            on { resolve(any(), any()) } doReturn user
        }
    }

    private fun createHandler(
        proxyUserResolver: ProxyUserResolver = signedIn("octocat"),
        config: BackendConfig = BackendConfig(),
    ): AdminHandler {
        whenever(sessionManager.cancelSession("test-session")).thenReturn(true)
        whenever(sessionManager.cancelSession("nonexistent")).thenReturn(false)
        whenever(sessionManager.cancelVerification("req-1")).thenReturn(true)
        whenever(sessionManager.cancelVerification("nonexistent")).thenReturn(false)

        return testInjector(config) {
            bind(SessionManager::class.java).toInstance(sessionManager)
            bind(VerificationManager::class.java).toInstance(verificationManager)
            bind(ServerStatus::class.java).toInstance(serverStatus)
            bind(ProxyUserResolver::class.java).toInstance(proxyUserResolver)
        }.handler<AdminHandler>()
    }

    private fun ApplicationTestBuilder.installAdmin(handler: AdminHandler) {
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
    }

    private suspend fun ApplicationTestBuilder.everyAdminRouteAnswers(status: HttpStatusCode) {
        val responses = listOf(
            client.get("/api/admin/status") {
                header(USER_HEADER, "octocat")
            },
            client.get("/api/admin/config") {
                header(USER_HEADER, "octocat")
            },
            client.delete("/api/admin/sessions/test-session") {
                header(USER_HEADER, "octocat")
            },
            client.delete("/api/admin/verifications/req-1") {
                header(USER_HEADER, "octocat")
            },
        )
        assertThat(
            responses.map {
                it.status
            },
        ).containsOnly(status)
    }

    @Test
    fun `whoami names the user the proxy signed in`() = testApplication {
        installAdmin(createHandler())

        val response = jsonClient().get("/api/admin/whoami")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        assertThat(response.body<AdminWhoamiResponse>().user).isEqualTo("octocat")
    }

    @Test
    fun `whoami gives a visitor nobody signed in the configured addresses`() = testApplication {
        val config = BackendConfig(
            server = ServerConfig(
                grafanaUrl = "https://grafana.example/",
                signInUrl = "https://auth.example/sign-in",
                signOutUrl = "https://auth.example/sign-out",
            ),
        )
        installAdmin(createHandler(proxyUserResolver = signedIn(null), config = config))

        val response = jsonClient().get("/api/admin/whoami")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        assertThat(response.body<AdminWhoamiResponse>()).isEqualTo(
            AdminWhoamiResponse(
                user = null,
                grafana = "https://grafana.example/",
                signIn = "https://auth.example/sign-in",
                signOut = "https://auth.example/sign-out",
            ),
        )
    }

    @Test
    fun `every admin route but whoami answers 403 when the proxy signed nobody in`() = testApplication {
        installAdmin(createHandler(proxyUserResolver = signedIn(null)))

        everyAdminRouteAnswers(HttpStatusCode.Forbidden)
        verify(sessionManager, never()).cancelSession(any())
        verify(sessionManager, never()).cancelVerification(any())
    }

    @Test
    fun `status endpoint answers the sessions and the load`() = testApplication {
        installAdmin(createHandler())

        val response = jsonClient().get("/api/admin/status")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        response.body<AdminStatusResponse>()
    }

    @Test
    fun `config endpoint returns server configuration`() = testApplication {
        installAdmin(createHandler())

        val response = jsonClient().get("/api/admin/config")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)

        val config = response.body<AdminConfigResponse>()
        assertThat(config.sessionManager.maxSessionsGlobal).isEqualTo(256)
        assertThat(config.verification.concurrency).isEqualTo(4)
        assertThat(config.verification.timeout.isPositive()).isTrue
        val thetaPortfolio = config.portfolios.single {
            it.id == Portfolios.ThetaFull.id
        }
        assertThat(thetaPortfolio.backends).isNotEmpty
        assertThat(
            config.portfolios.map {
                it.id
            },
        ).containsExactlyElementsOf(
            PortfolioRegistry.portfolios.map {
                it.id
            },
        )
    }

    @Test
    fun `cancel session returns 200 for an existing session and 404 otherwise`() = testApplication {
        installAdmin(createHandler())

        assertThat(client.delete("/api/admin/sessions/test-session").status).isEqualTo(HttpStatusCode.OK)
        assertThat(client.delete("/api/admin/sessions/nonexistent").status).isEqualTo(HttpStatusCode.NotFound)
    }

    @Test
    fun `cancel verification returns 200 for an existing verification and 404 otherwise`() = testApplication {
        installAdmin(createHandler())

        assertThat(client.delete("/api/admin/verifications/req-1").status).isEqualTo(HttpStatusCode.OK)
        assertThat(client.delete("/api/admin/verifications/nonexistent").status).isEqualTo(HttpStatusCode.NotFound)
    }
}
