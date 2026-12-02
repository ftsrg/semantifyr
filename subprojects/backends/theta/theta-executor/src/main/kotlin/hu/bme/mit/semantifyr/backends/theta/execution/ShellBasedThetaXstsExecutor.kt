/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.execution

import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import hu.bme.mit.semantifyr.backend.execution.ShellBasedBackendExecutor
import hu.bme.mit.semantifyr.backends.theta.THETA_BINARY
import hu.bme.mit.semantifyr.backends.theta.ThetaExecutionResult
import hu.bme.mit.semantifyr.backends.theta.ThetaExecutionSpecification
import hu.bme.mit.semantifyr.backends.theta.ThetaXstsExecutor

class ShellBasedThetaXstsExecutor :
    ShellBasedBackendExecutor(),
    ThetaXstsExecutor {

    override val binaryName = THETA_BINARY

    override fun availability(): AvailabilityReport {
        // The CLI is a JVM; a cold start on a loaded host exceeds the 2s default and AUTO falls back to Docker
        return probeAvailability(probeArgs = listOf("--version"), timeoutSeconds = 10)
    }

    override suspend fun execute(thetaExecutionSpecification: ThetaExecutionSpecification): ThetaExecutionResult {
        val exitCode = runProcess(
            arguments = thetaExecutionSpecification.command,
            workingDirectory = thetaExecutionSpecification.workingDirectory,
            logFile = thetaExecutionSpecification.logFile,
            errorFile = thetaExecutionSpecification.errorFile,
        )
        return ThetaExecutionResult(exitCode)
    }
}
