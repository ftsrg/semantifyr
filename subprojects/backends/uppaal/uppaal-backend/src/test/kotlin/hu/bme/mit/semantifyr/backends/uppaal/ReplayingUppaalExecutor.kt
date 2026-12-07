/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal

import hu.bme.mit.semantifyr.backend.CapturedToolOutput
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutionResult
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutionSpecification
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutor
import hu.bme.mit.semantifyr.executor.AvailabilityReport

class ReplayingUppaalExecutor(
    case: String,
) : UppaalExecutor {
    private val captured = CapturedToolOutput("uppaal", case)
    private val shell by lazy {
        UppaalExecutor.shell()
    }

    override fun checkAvailability(): AvailabilityReport {
        return AvailabilityReport.Available
    }

    override suspend fun execute(uppaalExecutionSpecification: UppaalExecutionSpecification): UppaalExecutionResult {
        val outputs = listOfNotNull(uppaalExecutionSpecification.logFile, uppaalExecutionSpecification.errorFile)
        val exitCode = captured.replay("execute", uppaalExecutionSpecification.workingDirectory, outputs) {
            shell.execute(uppaalExecutionSpecification).exitCode
        }
        return UppaalExecutionResult(exitCode)
    }
}
