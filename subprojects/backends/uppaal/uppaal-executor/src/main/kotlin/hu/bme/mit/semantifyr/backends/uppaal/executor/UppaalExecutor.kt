/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.executor

import hu.bme.mit.semantifyr.executor.BackendExecutor
import hu.bme.mit.semantifyr.executor.ExecutorKey
import java.io.File

const val UPPAAL_BINARY = "verifyta"

@JvmField
val UppaalExecutorKey = ExecutorKey<UppaalExecutor>(
    name = "uppaal",
    unavailableHints = listOf(
        "Install Uppaal (https://uppaal.org) and ensure the '$UPPAAL_BINARY' binary is on PATH.",
        "On a typical Uppaal install the binary is under <uppaal>/bin-Linux/$UPPAAL_BINARY.",
        "Uppaal verifies only with an active licence: get a key at https://uppaal.org and run '$UPPAAL_BINARY --key <key>'.",
    ),
) {
    UppaalExecutor.autoDetect()
}

class UppaalExecutionResult(
    val exitCode: Int,
)

class UppaalExecutionSpecification(
    val workingDirectory: File,
    val command: List<String>,
    val logFile: File? = null,
    val errorFile: File? = null,
)

interface UppaalExecutor : BackendExecutor {
    suspend fun execute(uppaalExecutionSpecification: UppaalExecutionSpecification): UppaalExecutionResult

    companion object {
        fun shell(): UppaalExecutor {
            return ShellBasedUppaalExecutor()
        }

        fun autoDetect(): UppaalExecutor {
            return shell()
        }
    }
}
