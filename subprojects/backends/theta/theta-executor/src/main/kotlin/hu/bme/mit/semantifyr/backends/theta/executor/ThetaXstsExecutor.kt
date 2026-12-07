/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.executor

import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.BackendExecutor
import hu.bme.mit.semantifyr.executor.ExecutorKey
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import java.io.File
import java.util.Properties

const val THETA_BINARY = "theta-xsts-cli"

@JvmField
val THETA_DEFAULT_IMAGE = readThetaDefaultImage()

private fun readThetaDefaultImage(): String {
    val properties = Properties()
    val stream = checkNotNull(ThetaXstsExecutor::class.java.getResourceAsStream("/theta.properties")) {
        "theta.properties is missing"
    }
    stream.use {
        properties.load(it)
    }
    return properties.getProperty("image")
}

@JvmField
val ThetaExecutorKey = ExecutorKey(
    name = "theta",
    unavailableHints = listOf(
        "Put $THETA_BINARY on PATH.",
        "Or install Docker, which runs the image $THETA_DEFAULT_IMAGE.",
    ),
) {
    ThetaXstsExecutor.autoDetect()
}

class ThetaExecutionResult(
    val exitCode: Int,
)

class ThetaExecutionSpecification(
    val workingDirectory: File,
    val command: List<String>,
    val logFile: File? = null,
    val errorFile: File? = null,
)

interface ThetaXstsExecutor : BackendExecutor {
    suspend fun execute(thetaExecutionSpecification: ThetaExecutionSpecification): ThetaExecutionResult

    companion object {
        private val logger by loggerFactory()

        fun shell(): ThetaXstsExecutor {
            return ShellBasedThetaXstsExecutor()
        }

        fun docker(image: String = THETA_DEFAULT_IMAGE): ThetaXstsExecutor {
            return DockerBasedThetaXstsExecutor(image)
        }

        fun autoDetect(image: String = THETA_DEFAULT_IMAGE): ThetaXstsExecutor {
            return autoDetect(shell(), docker(image))
        }

        fun of(choice: ThetaExecutorChoice, image: String): ThetaXstsExecutor {
            return when (choice) {
                ThetaExecutorChoice.Auto -> autoDetect(image)
                ThetaExecutorChoice.Shell -> shell()
                ThetaExecutorChoice.Docker -> docker(image)
            }
        }

        internal fun autoDetect(shell: ThetaXstsExecutor, docker: ThetaXstsExecutor): ThetaXstsExecutor {
            logger.debug { "Auto-detecting Theta executor" }
            val shellAvailability = shell.checkAvailability()
            if (shellAvailability !is AvailabilityReport.Unavailable) {
                logger.debug { "Theta auto-detect: shell available" }
                return shell
            }
            logger.debug { "Theta auto-detect: shell unavailable, falling back to Docker" }
            val dockerAvailability = docker.checkAvailability()
            if (dockerAvailability is AvailabilityReport.Unavailable) {
                error("${shellAvailability.reason} and ${dockerAvailability.reason}")
            }
            return docker
        }
    }
}
