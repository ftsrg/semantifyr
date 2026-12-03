/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.server

import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.ServerConfig
import hu.bme.mit.semantifyr.live.backend.ServerStatus
import hu.bme.mit.semantifyr.live.backend.SessionManagerConfig
import hu.bme.mit.semantifyr.live.backend.data.BackendResponse
import hu.bme.mit.semantifyr.live.backend.data.FlavorsResponse
import hu.bme.mit.semantifyr.live.backend.data.HealthResponse
import hu.bme.mit.semantifyr.live.backend.data.InfoResponse
import hu.bme.mit.semantifyr.live.backend.data.LibrariesResponse
import hu.bme.mit.semantifyr.live.backend.data.PortfoliosResponse
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionManager
import hu.bme.mit.semantifyr.live.backend.testing.handler
import hu.bme.mit.semantifyr.live.backend.testing.installSemantifyrApp
import hu.bme.mit.semantifyr.live.backend.testing.jsonClient
import hu.bme.mit.semantifyr.live.backend.testing.testInjector
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.kotlin.mock
import java.nio.file.Files
import java.nio.file.Path

class ApiRoutesHandlerTest {

    private companion object {
        val defaultHandler by lazy {
            createHandler()
        }

        fun createHandler(config: BackendConfig = BackendConfig()): ApiRoutesHandler {
            val sessionManager = mock<SessionManager>()
            val serverStatus = ServerStatus().also {
                it.markStartNow()
            }

            return testInjector(config) {
                bind(SessionManager::class.java).toInstance(sessionManager)
                bind(ServerStatus::class.java).toInstance(serverStatus)
            }.handler<ApiRoutesHandler>()
        }
    }

    @Test
    fun `health endpoint returns 200 with status`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val health = client.get("/api/health").body<HealthResponse>()
        assertThat(health.status).isEqualTo("ok")
    }

    @Test
    fun `info endpoint returns server info`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val response = client.get("/api/info")
        assertThat(response.status).isEqualTo(HttpStatusCode.OK)
        response.body<InfoResponse>()
    }

    @Test
    fun `health endpoint returns JSON content type`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }

        val response = client.get("/api/health")
        assertThat(response.contentType()?.withoutParameters())
            .isEqualTo(ContentType.Application.Json)
    }

    @Test
    fun `flavors endpoint lists all registered flavors`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val flavors = client.get("/api/flavors").body<FlavorsResponse>()
        val ids = flavors.flavors.map { it.id }
        assertThat(ids).containsExactly("oxsts", "oxsts-with-gamma-library", "oxsts-with-sysml-library", "gamma")
    }

    @Test
    fun `flavors endpoint reports verification capability per flavor`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val flavors = client.get("/api/flavors").body<FlavorsResponse>()

        val oxsts = flavors.flavors.first { it.id == "oxsts" }
        assertThat(oxsts.verificationCommand).isEqualTo("oxsts.case.verify")
        assertThat(oxsts.validateWitnessCommand).isEqualTo("oxsts.case.validateWitness")
        assertThat(oxsts.validateWitnessByCase).isFalse()
        assertThat(oxsts.description).isNotBlank()

        val gamma = flavors.flavors.first { it.id == "gamma" }
        assertThat(gamma.validateWitnessCommand).isEqualTo("gamma.witness.validate")
        assertThat(gamma.validateWitnessByCase).isTrue()
    }

    @Test
    fun `flavors endpoint names the library a session of the flavor loads`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val flavors = client.get("/api/flavors").body<FlavorsResponse>()

        val libraries = flavors.flavors.associate {
            it.id to it.library
        }
        assertThat(libraries).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "oxsts" to null,
                "oxsts-with-gamma-library" to "gamma",
                "oxsts-with-sysml-library" to "sysml",
                "gamma" to "gamma",
            ),
        )
    }

    @Test
    fun `flavors endpoint names a new document in the extension its language writes`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val flavors = client.get("/api/flavors").body<FlavorsResponse>()

        val fileNames = flavors.flavors.associate {
            it.id to it.fileName
        }
        assertThat(fileNames).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "oxsts" to "snippet.semantifyr",
                "oxsts-with-gamma-library" to "snippet.semantifyr",
                "oxsts-with-sysml-library" to "snippet.semantifyr",
                "gamma" to "snippet.gamma",
            ),
        )
    }

    @Test
    fun `portfolios endpoint exposes the demo portfolio set`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val response = client.get("/api/portfolios").body<PortfoliosResponse>()
        val ids = response.portfolios.map {
            it.id
        }
        assertThat(ids).containsExactly(
            "smart",
            "all-agree",
            "theta",
            "nuxmv-ic3-invar",
            "spin-safe-dfs",
            "uppaal-default",
        )
        val smart = response.portfolios.first { it.id == "smart" }
        assertThat(smart.displayName).isEqualTo("Smart")
        assertThat(response.defaultPortfolio).isEqualTo("smart")
    }

    @Test
    fun `portfolios endpoint marks a portfolio over several backends combined and names a single-backend one after its backend`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }
        val client = jsonClient()

        val portfolios = client.get("/api/portfolios").body<PortfoliosResponse>().portfolios.associateBy {
            it.id
        }

        val smart = portfolios.getValue("smart")
        assertThat(smart.combined).isTrue()
        assertThat(smart.backends.size).isGreaterThan(1)
        val nuxmv = portfolios.getValue("nuxmv-ic3-invar")
        assertThat(nuxmv.combined).isFalse()
        assertThat(nuxmv.backends).containsExactly(BackendResponse(id = "nuxmv", displayName = nuxmv.displayName))
    }

    @Test
    fun `the website can read health, flavors and portfolios from another origin`() = testApplication {
        val handler = defaultHandler
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }

        for (path in listOf("/api/health", "/api/flavors", "/api/portfolios")) {
            val response = client.get(path) {
                header(HttpHeaders.Origin, "https://semantifyr.org")
            }
            assertThat(response.headers[HttpHeaders.AccessControlAllowOrigin]).`as`(path).isEqualTo("*")
        }
        val info = client.get("/api/info") {
            header(HttpHeaders.Origin, "https://semantifyr.org")
        }
        assertThat(info.headers[HttpHeaders.AccessControlAllowOrigin]).isNull()
    }

    @Test
    fun `libraries endpoint lists every model file of each library`(@TempDir tmp: Path) = testApplication {
        val semanticLibraries = tmp.resolve("semantic-libraries")
        val webRoot = tmp.resolve("web")
        val files = listOf(
            "semantic-libraries/gamma/Statecharts.semantifyr",
            "semantic-libraries/gamma/Ports.semantifyr",
            "semantic-libraries/sysml/States.semantifyr",
            "web/sysml-worker/library/Verification.sysml",
            "web/sysml-worker/library/Kernel Libraries/Kernel Data Type Library/ScalarValues.kerml",
            "web/sysml-worker/library/Kernel Libraries/Kernel Data Type Library/.meta.json",
        )
        for (file in files) {
            val path = tmp.resolve(file)
            Files.createDirectories(path.parent)
            Files.writeString(path, "")
        }
        val handler = createHandler(
            config = BackendConfig(
                server = ServerConfig(webRootDirectory = webRoot.toString()),
                sessionManager = SessionManagerConfig(semanticLibrariesDirectory = semanticLibraries.toString()),
            ),
        )
        installSemantifyrApp {
            with(handler) {
                configure()
            }
        }

        val libraries = jsonClient().get("/api/libraries").body<LibrariesResponse>()

        assertThat(libraries.builtin).containsExactly("standard.semantifyr")
        assertThat(libraries.semantic).containsOnlyKeys("oxsts-with-gamma-library", "oxsts-with-sysml-library", "gamma")
        assertThat(libraries.semantic["gamma"]).containsExactly("Ports.semantifyr", "Statecharts.semantifyr")
        assertThat(libraries.semantic["oxsts-with-sysml-library"]).containsExactly("States.semantifyr")
        assertThat(libraries.sysml).containsExactly("Kernel Libraries/Kernel Data Type Library/ScalarValues.kerml", "Verification.sysml")
    }
}
