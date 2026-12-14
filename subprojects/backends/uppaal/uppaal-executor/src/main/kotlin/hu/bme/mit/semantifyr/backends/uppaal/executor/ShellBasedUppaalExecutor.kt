/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.executor

import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ShellBasedBackendExecutor
import java.nio.file.Files
import kotlin.io.path.deleteIfExists
import kotlin.io.path.writeText

// verifyta may renew its licence lease over the network before it verifies
private const val PROBE_TIMEOUT_SECONDS = 10L

class ShellBasedUppaalExecutor(
    override val binaryName: String = UPPAAL_BINARY,
) : ShellBasedBackendExecutor(),
    UppaalExecutor {

    // verifyta answers -v without a licence and refuses only a verification
    override fun checkAvailability(): AvailabilityReport {
        val model = Files.createTempFile("semantifyr-uppaal-probe", ".xml")
        try {
            model.writeText(checkNotNull(ShellBasedUppaalExecutor::class.java.getResource("probe.xml")).readText())
            return probeAvailability(listOf("-q", "-s", model.toString()), PROBE_TIMEOUT_SECONDS)
        } finally {
            model.deleteIfExists()
        }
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
