/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.nuxmv

import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutionResult
import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutionSpecification
import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutor
import hu.bme.mit.semantifyr.backend.CapturedToolOutput
import hu.bme.mit.semantifyr.executor.AvailabilityReport

class ReplayingNuxmvExecutor(
    case: String,
) : NuxmvExecutor {
    private val captured = CapturedToolOutput("nuxmv", case)
    private val shell by lazy {
        NuxmvExecutor.shell()
    }

    override fun checkAvailability(): AvailabilityReport {
        return AvailabilityReport.Available
    }

    override suspend fun execute(nuxmvExecutionSpecification: NuxmvExecutionSpecification): NuxmvExecutionResult {
        val outputs = listOfNotNull(nuxmvExecutionSpecification.logFile, nuxmvExecutionSpecification.errorFile)
        val exitCode = captured.replay("execute", nuxmvExecutionSpecification.workingDirectory, outputs) {
            shell.execute(nuxmvExecutionSpecification).exitCode
        }
        return NuxmvExecutionResult(exitCode)
    }
}
