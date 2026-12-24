/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin

import hu.bme.mit.semantifyr.backend.CapturedToolOutput
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutionResult
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutionSpecification
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutor
import hu.bme.mit.semantifyr.backends.spin.executor.SpinReplaySpecification
import hu.bme.mit.semantifyr.executor.AvailabilityReport

class ReplayingSpinExecutor(
    case: String,
) : SpinExecutor {
    private val captured = CapturedToolOutput("spin", case)
    private val shell by lazy {
        SpinExecutor.shell()
    }

    override fun checkAvailability(): AvailabilityReport {
        return AvailabilityReport.Available
    }

    override suspend fun execute(specification: SpinExecutionSpecification): SpinExecutionResult {
        val trail = specification.workingDirectory.resolve("${specification.modelFileName}.trail")
        val outputs = listOfNotNull(specification.logFile, specification.errorFile, trail)
        val step = if (specification.statementMerging) {
            "execute"
        } else {
            "execute-unmerged"
        }
        val exitCode = captured.replay(step, specification.workingDirectory, outputs) {
            shell.execute(specification).exitCode
        }
        return SpinExecutionResult(exitCode)
    }

    override suspend fun replayTrail(specification: SpinReplaySpecification): SpinExecutionResult {
        val exitCode = captured.replay("replay", specification.workingDirectory, listOf(specification.logFile)) {
            shell.replayTrail(specification).exitCode
        }
        return SpinExecutionResult(exitCode)
    }
}
