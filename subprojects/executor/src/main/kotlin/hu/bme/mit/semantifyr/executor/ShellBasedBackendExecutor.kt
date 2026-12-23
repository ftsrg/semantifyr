/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.utils.process.ContainedProcess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

abstract class ShellBasedBackendExecutor : BackendExecutor {

    protected val logger by loggerFactory()

    protected abstract val binaryName: String

    protected fun probeAvailability(
        probeArgs: List<String>,
        timeoutSeconds: Long = 2,
        expectedExitCode: Int = 0,
        binary: String = binaryName,
    ): AvailabilityReport {
        val probeCommand = (listOf(binary) + probeArgs).joinToString(" ")
        val contained = try {
            ContainedProcess.start(listOf(binary) + probeArgs) {
                redirectOutput(ProcessBuilder.Redirect.DISCARD)
            }
        } catch (_: IOException) {
            logger.debug { "$binary is not on PATH" }
            return AvailabilityReport.Unavailable("$binary is not on PATH")
        }
        // a tool that fills its error pipe waits for a reader
        val errorLines = CompletableFuture.supplyAsync(
            {
                contained.process.errorStream.bufferedReader().readLines()
            },
            Thread::startVirtualThread,
        )
        val report = try {
            if (!contained.process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                AvailabilityReport.Unavailable("$probeCommand did not answer within ${timeoutSeconds}s")
            } else if (contained.process.exitValue() != expectedExitCode) {
                AvailabilityReport.Unavailable(refusalOf(probeCommand, contained.process.exitValue(), errorLines.join()))
            } else {
                AvailabilityReport.Available
            }
        } finally {
            contained.destroy()
        }
        logger.debug { "$binary probe: $report" }
        return report
    }

    // a binary that refuses names its cause first, such as a missing licence
    private fun refusalOf(
        probeCommand: String,
        exitCode: Int,
        errorLines: List<String>,
    ): String {
        val refusal = "$probeCommand exited with code $exitCode"
        val cause = errorLines.firstOrNull {
            it.isNotBlank()
        } ?: return refusal
        return "$refusal: ${cause.trim()}"
    }

    protected suspend fun runProcess(
        arguments: List<String>,
        workingDirectory: File,
        logFile: File? = null,
        errorFile: File? = null,
    ): Int = coroutineScope {
        logger.info { "Starting $binaryName in ${workingDirectory.absolutePath}" }
        logger.debug { "$binaryName command: ${arguments.joinToString(" ")}" }

        prepareOutputFiles(logFile, errorFile)

        // on Windows appendTo opens without FILE_WRITE_DATA, which a Cygwin tool such as Spin takes for a read-only stream
        val logRedirect = logFile?.let {
            ProcessBuilder.Redirect.to(it)
        } ?: ProcessBuilder.Redirect.DISCARD

        val errorRedirect = errorFile?.let {
            ProcessBuilder.Redirect.to(it)
        } ?: ProcessBuilder.Redirect.DISCARD

        currentCoroutineContext().ensureActive()

        val contained = ContainedProcess.start(listOf(binaryName) + arguments) {
            directory(workingDirectory)
            redirectOutput(logRedirect)
            redirectError(errorRedirect)
        }
        val process = contained.process

        logger.debug { "$binaryName process started (pid ${process.pid()})" }

        ShellProcessTracker.tracking(contained) {
            try {
                runInterruptible(Dispatchers.IO) {
                    process.waitFor()
                }
            } finally {
                withContext(NonCancellable) {
                    if (process.isAlive) {
                        logger.info { "Destroying $binaryName (pid ${process.pid()}) on cancellation" }
                    }
                    contained.destroy()
                }
            }
        }

        val exitCode = process.exitValue()
        logger.info { "$binaryName exited with code $exitCode" }
        exitCode
    }

}
