/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.execution

import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import hu.bme.mit.semantifyr.backend.execution.ShellBasedBackendExecutor
import hu.bme.mit.semantifyr.backends.spin.SPIN_BINARY
import hu.bme.mit.semantifyr.backends.spin.SpinExecutionResult
import hu.bme.mit.semantifyr.backends.spin.SpinExecutionSpecification
import hu.bme.mit.semantifyr.backends.spin.SpinExecutor
import hu.bme.mit.semantifyr.backends.spin.SpinReplaySpecification

class ShellBasedSpinExecutor(
    override val binaryName: String = SPIN_BINARY,
    private val compilerName: String = "gcc",
) : ShellBasedBackendExecutor(),
    SpinExecutor {

    // spin preprocesses the model and compiles every search with gcc, so spin alone answers -V yet cannot verify
    override fun availability(): AvailabilityReport {
        val spin = probeAvailability(listOf("-V"))
        if (spin is AvailabilityReport.Unavailable) {
            return spin
        }
        return probeAvailability(listOf("--version"), binary = compilerName)
    }

    override suspend fun execute(specification: SpinExecutionSpecification): SpinExecutionResult {
        val arguments = searchArguments(specification)
        val exitCode = runProcess(
            arguments = arguments,
            workingDirectory = specification.workingDirectory,
            logFile = specification.logFile,
            errorFile = specification.errorFile,
        )
        return SpinExecutionResult(exitCode)
    }

    // a Spin option such as -o3 goes before -search, which hands the options after it to the compiler and pan
    fun searchArguments(specification: SpinExecutionSpecification): List<String> {
        val mergingArguments = if (specification.statementMerging) {
            emptyList()
        } else {
            listOf("-o3")
        }
        val depthArguments = specification.maxSearchDepth?.let {
            listOf("-m$it")
        } ?: emptyList()
        val vectorArguments = specification.vectorSize?.let {
            listOf("-DVECTORSZ=$it")
        } ?: emptyList()
        return mergingArguments + listOf("-search") + depthArguments + vectorArguments + specification.extraArguments + listOf(specification.modelFileName)
    }

    override suspend fun replayTrail(specification: SpinReplaySpecification): SpinExecutionResult {
        val arguments = listOf("-t", "-p", "-g", specification.modelFileName)
        val exitCode = runProcess(
            arguments = arguments,
            workingDirectory = specification.workingDirectory,
            logFile = specification.logFile,
            errorFile = specification.errorFile,
        )
        return SpinExecutionResult(exitCode)
    }
}
