/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.groups.default
import com.github.ajalt.clikt.parameters.groups.mutuallyExclusiveOptions
import com.github.ajalt.clikt.parameters.groups.single
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.switch
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.verifier.CompilationFailedException
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import org.slf4j.LoggerFactory
import kotlin.coroutines.cancellation.CancellationException

private val logger = LoggerFactory.getLogger("hu.bme.mit.semantifyr.cli.common.CaseVerification")

enum class VerifyOutput {
    Text,
    Quiet,
    Json,
}

fun SuspendingCliktCommand.verifyOutputOption() = mutuallyExclusiveOptions(
    option().switch("-q" to VerifyOutput.Quiet, "--quiet" to VerifyOutput.Quiet)
        .help("Only the verdict of each case."),
    option().switch("--json" to VerifyOutput.Json)
        .help("One JSON object per case, one per line."),
).single().default(VerifyOutput.Text)

suspend fun SuspendingCliktCommand.verifyCase(
    output: VerifyOutput,
    caseName: String,
    verify: suspend () -> VerificationOutcome,
): ExitCode {
    if (output == VerifyOutput.Text) {
        echo("Verifying $caseName ...")
    }
    val outcome = try {
        verify()
    } catch (exception: CancellationException) {
        throw exception
    } catch (exception: Exception) {
        val message = exception.message ?: exception::class.simpleName
        if (exception is CompilationFailedException || exception is LocatedDiagnosticException) {
            echoCaseFailure(output, "COMPILATION_ERROR", CaseFailureLine(caseName, ExitCode.Compilation.code, CasePhase.Compilation, message))
            echo("error: Compiling $caseName failed: $message", err = true)
            logger.debug(exception) { "Compiling $caseName failed" }
            return ExitCode.Compilation
        }
        echoCaseFailure(output, "INTERNAL_ERROR", CaseFailureLine(caseName, ExitCode.Internal.code, CasePhase.Verification, message))
        echo("error: Verifying $caseName failed: $message", err = true)
        logger.debug(exception) { "Verifying $caseName failed" }
        return ExitCode.Internal
    }
    echoWarnings(
        caseName,
        outcome.report.warnings.map {
            it.text
        },
    )
    val report = outcome.reportPath.toAbsolutePath().normalize()
    val result = outcome.report.result
    val exitCode = ExitCode.of(result.verdict)
    when (output) {
        VerifyOutput.Text -> {
            val message = result.message?.let {
                " - $it"
            } ?: ""
            echo("  ${verdictTag(result.verdict)} (${result.metrics.verifier.compilationDuration + result.metrics.totalDuration})$message")
            echo("  report: $report")
        }
        VerifyOutput.Quiet -> {
            echo(verdictTag(result.verdict))
        }
        VerifyOutput.Json -> {
            echo(jsonLineFormat.encodeToString(VerifyOutcomeLine(caseName, exitCode.code, report.toString(), result.metrics.verifier.compilationDuration, result.metrics.totalDuration)))
        }
    }
    return exitCode
}

fun SuspendingCliktCommand.echoWarnings(
    caseName: String,
    warnings: List<String>,
) {
    for (warning in warnings) {
        echo("warning: $caseName: $warning", err = true)
    }
}

private fun SuspendingCliktCommand.echoCaseFailure(
    output: VerifyOutput,
    tag: String,
    line: CaseFailureLine,
) {
    when (output) {
        VerifyOutput.Text -> {
            echo("  $tag")
        }
        VerifyOutput.Quiet -> {
            echo(tag)
        }
        VerifyOutput.Json -> {
            echo(jsonLineFormat.encodeToString(line))
        }
    }
}

fun verdictTag(verdict: VerificationVerdict): String {
    return when (verdict) {
        VerificationVerdict.Passed -> "PASSED"
        VerificationVerdict.Failed -> "FAILED"
        VerificationVerdict.Inconclusive -> "INCONCLUSIVE"
        VerificationVerdict.Timeout -> "TIMEOUT"
        VerificationVerdict.Errored -> "ERRORED"
        VerificationVerdict.NotSupported -> "NOT_SUPPORTED"
    }
}
