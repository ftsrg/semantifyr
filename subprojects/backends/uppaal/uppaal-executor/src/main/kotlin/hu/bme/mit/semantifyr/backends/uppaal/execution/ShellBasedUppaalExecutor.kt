/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.execution

import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import hu.bme.mit.semantifyr.backend.execution.ShellBasedBackendExecutor
import hu.bme.mit.semantifyr.backends.uppaal.UPPAAL_BINARY
import hu.bme.mit.semantifyr.backends.uppaal.UppaalExecutionResult
import hu.bme.mit.semantifyr.backends.uppaal.UppaalExecutionSpecification
import hu.bme.mit.semantifyr.backends.uppaal.UppaalExecutor

class ShellBasedUppaalExecutor :
    ShellBasedBackendExecutor(),
    UppaalExecutor {
    override val binaryName = UPPAAL_BINARY

    override fun availability(): AvailabilityReport {
        return probeAvailability(listOf("-v"))
    }

    override suspend fun execute(uppaalExecutionSpecification: UppaalExecutionSpecification): UppaalExecutionResult {
        val exitCode = runProcess(
            arguments = uppaalExecutionSpecification.command,
            workingDirectory = uppaalExecutionSpecification.workingDirectory,
            logFile = uppaalExecutionSpecification.logFile,
            errorFile = uppaalExecutionSpecification.errorFile,
        )
        return UppaalExecutionResult(exitCode)
    }
}
