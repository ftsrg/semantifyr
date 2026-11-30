/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.data

import hu.bme.mit.semantifyr.live.backend.Flavor
import kotlinx.serialization.Serializable
import kotlin.time.Duration
import kotlin.time.Instant

@Serializable
data class HealthResponse(
    val status: String,
)

@Serializable
data class InfoResponse(
    val uptime: Duration,
    val startedAt: Instant,
    val version: String,
    val commit: String,
    val activeSessions: Int,
    val maxSessions: Int,
)

@Serializable
data class FlavorResponse(
    val id: String,
    val displayName: String,
    val description: String,
    val languageId: String,
    val fileName: String,
    val verificationCommand: String,
    val discoveryCommand: String,
    val validateWitnessCommand: String?,
    val validateWitnessByCase: Boolean,
    val compiledOxstsCommand: String?,
) {
    companion object {
        fun fromFlavor(flavor: Flavor, fileName: String) = FlavorResponse(
            id = flavor.id,
            displayName = flavor.displayName,
            description = flavor.description,
            languageId = flavor.language.id,
            fileName = fileName,
            verificationCommand = flavor.verificationCommand,
            discoveryCommand = flavor.discoveryCommand,
            validateWitnessCommand = flavor.validateWitnessCommand,
            validateWitnessByCase = flavor.validateWitnessByCase,
            compiledOxstsCommand = flavor.compiledOxstsCommand,
        )
    }
}

@Serializable
data class PortfolioResponse(
    val id: String,
    val displayName: String,
    val description: String,
    val available: Boolean,
)

@Serializable
data class PortfoliosResponse(
    val portfolios: List<PortfolioResponse>,
    val defaultPortfolio: String,
)

@Serializable
data class FlavorsResponse(
    val flavors: List<FlavorResponse>,
)

// each library's files by their path under the library's root
@Serializable
data class LibrariesResponse(
    val builtin: List<String>,
    // by flavor, the files a session of the flavor has under its Library directory
    val semantic: Map<String, List<String>>,
    // the SysML v2 standard library the SysML worker loads
    val sysml: List<String>,
)

@Serializable
data class AdminStatusResponse(
    val sessions: List<SessionInfo>,
    val load: AdminLoadResponse,
)

@Serializable
data class AdminLoadResponse(
    val activeSessions: Int,
    val maxSessions: Int,
    val runningVerifications: Int,
    val queuedVerifications: Int,
    val verificationPermits: Int,
    val uptime: Duration,
)

@Serializable
enum class VerificationKind {
    Verify,
    Validate,
}

@Serializable
enum class VerificationState {
    Queued,
    Running,
}

@Serializable
data class ActiveVerificationInfo(
    val verificationId: String,
    val portfolioId: String,
    val kind: VerificationKind,
    val state: VerificationState,
    val elapsed: Duration = Duration.ZERO,
)

@Serializable
data class SessionInfo(
    val sessionId: String,
    val remoteIp: String,
    val flavorId: String,
    val kind: String,
    val languageId: String,
    val uptime: Duration,
    val runningCount: Int,
    val queuedCount: Int,
    val workingDirectory: String,
    val activeVerifications: List<ActiveVerificationInfo>,
)

@Serializable
data class AdminWhoamiResponse(
    val user: String,
)

@Serializable
data class AdminConfigResponse(
    val server: AdminServerConfigResponse,
    val sessionManager: AdminSessionManagerConfigResponse,
    val verification: AdminVerificationConfigResponse,
    val portfolios: List<AdminPortfolioResponse>,
)

@Serializable
data class AdminServerConfigResponse(
    val port: Int,
    val pingPeriod: Duration,
    val pingTimeout: Duration,
    val webRootDirectory: String?,
    val wsHandshakesPerPeriod: Int,
    val wsHandshakeRatePeriod: Duration,
    val maxWsFrameSize: Long,
)

@Serializable
data class AdminSessionManagerConfigResponse(
    val maxSessionsGlobal: Int,
    val semanticLibrariesDirectory: String?,
    val rootWorkDirectory: String,
)

@Serializable
data class AdminVerificationConfigResponse(
    val concurrency: Int,
    val timeout: Duration,
    val maxPendingPerSession: Int,
)

@Serializable
data class AdminPortfolioResponse(
    val id: String,
    val backends: List<String>,
)
