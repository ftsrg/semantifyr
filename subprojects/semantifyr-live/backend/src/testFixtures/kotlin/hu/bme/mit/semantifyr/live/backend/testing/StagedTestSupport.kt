/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.testing

import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.ServerConfig
import hu.bme.mit.semantifyr.live.backend.SessionManagerConfig
import java.nio.file.Path

object StagedTestSupport {

    val oxstsSmokeModel: Path = Path.of("../../../oxsts-test-models/smoke/smoke.semantifyr")
    val gammaSmokeDirectory: Path = Path.of("../../frontends/gamma/models/smoke")
    val sysmlSmokeDirectory: Path = Path.of("../../frontends/sysml/models/smoke")

    val semanticLibrariesDirectory by lazy {
        stagedPath("semantifyr.live.semanticLibraries")
    }

    val gammaCompiledModel by lazy {
        stagedPath("semantifyr.live.gammaCompiledModel")
    }

    val sysmlCompiledModel by lazy {
        stagedPath("semantifyr.live.sysmlCompiledModel")
    }

    private fun stagedPath(property: String): Path {
        val path = checkNotNull(System.getProperty(property)) {
            "The system property $property is not set"
        }
        return Path.of(path)
    }

    fun config(
        rootWorkDirectory: Path,
        maxSessionsGlobal: Int = 4,
    ): BackendConfig {
        return BackendConfig(
            server = ServerConfig(wsHandshakesPerPeriod = 100_000),
            sessionManager = SessionManagerConfig(
                rootWorkDirectory = rootWorkDirectory.toString(),
                semanticLibrariesDirectory = semanticLibrariesDirectory.toString(),
                maxSessionsGlobal = maxSessionsGlobal,
            ),
        )
    }
}
