/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.nuxmv.executor

import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ShellBasedBackendExecutor

class ShellBasedNuxmvExecutor :
    ShellBasedBackendExecutor(),
    NuxmvExecutor {
    override val binaryName = NUXMV_BINARY

    override fun checkAvailability(): AvailabilityReport {
        return probeAvailability(probeArgs = listOf("-h"), expectedExitCode = 2)
    }

    override suspend fun execute(nuxmvExecutionSpecification: NuxmvExecutionSpecification): NuxmvExecutionResult {
        val exitCode = runProcess(
            arguments = listOf("-source", nuxmvExecutionSpecification.commandFile.absolutePath),
            workingDirectory = nuxmvExecutionSpecification.workingDirectory,
            logFile = nuxmvExecutionSpecification.logFile,
            errorFile = nuxmvExecutionSpecification.errorFile,
        )
        return NuxmvExecutionResult(exitCode)
    }
}
