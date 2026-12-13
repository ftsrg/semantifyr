/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.executor

import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ShellBasedBackendExecutor
import hu.bme.mit.semantifyr.utils.process.ContainedProcess
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.deleteIfExists
import kotlin.io.path.writeText

private const val PROBE_MODEL = "<nta><template><name>P</name><location id=\"a\"/><init ref=\"a\"/></template><system>system P;</system><queries><query><formula>A[] true</formula></query></queries></nta>"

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
            model.writeText(PROBE_MODEL)
            return probeVerification(model)
        } finally {
            model.deleteIfExists()
        }
    }

    private fun probeVerification(model: Path): AvailabilityReport {
        val contained = try {
            ContainedProcess.start(listOf(binaryName, "-q", "-s", model.toString())) {
                redirectOutput(ProcessBuilder.Redirect.DISCARD)
            }
        } catch (_: IOException) {
            return AvailabilityReport.Unavailable("$binaryName is not on PATH")
        }
        try {
            val process = contained.process
            if (!process.waitFor(PROBE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                return AvailabilityReport.Unavailable("$binaryName did not verify a probe model within ${PROBE_TIMEOUT_SECONDS}s")
            }
            if (process.exitValue() == 0) {
                return AvailabilityReport.Available
            }
            val refusal = "$binaryName refused to verify a probe model with exit code ${process.exitValue()}"
            val cause = process.errorStream.bufferedReader().readLines().firstOrNull {
                it.isNotBlank()
            } ?: return AvailabilityReport.Unavailable(refusal)
            return AvailabilityReport.Unavailable("$refusal: ${cause.trim()}")
        } finally {
            contained.destroy()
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
