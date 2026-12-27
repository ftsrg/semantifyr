/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.testing.test
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.verifier.ReportWarning
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.fakeVerificationReport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.io.IOException
import kotlin.io.path.Path

class CaseVerificationTest {

    private class VerifyingCommand(
        private val verify: suspend () -> VerificationOutcome,
    ) : SuspendingCliktCommand("verify") {
        private val output by verifyOutputOption()

        var exitCode: ExitCode? = null

        override suspend fun run() {
            exitCode = verifyCase(output, "model::Case", verify)
        }
    }

    @Test
    suspend fun `an exception that is no compilation failure is an internal error of the verification`() {
        val command = VerifyingCommand {
            throw IOException("report.json cannot be written")
        }

        val result = command.test(listOf("--json")) {
            command.execute(it)
        }

        assertThat(command.exitCode).isEqualTo(ExitCode.Internal)
        val line = jsonLines<CaseFailureLine>(result.stdout).single()
        assertThat(line.exitCode).isEqualTo(ExitCode.Internal.code)
        assertThat(line.phase).isEqualTo(CasePhase.Verification)
        assertThat(result.stderr).contains("Verifying model::Case failed: report.json cannot be written")
    }

    @Test
    suspend fun `an error at a place in the model is a compilation failure`() {
        val command = VerifyingCommand {
            throw LocatedDiagnosticException(emptyList(), "behavior exhibits two states")
        }

        val result = command.test(listOf("--json")) {
            command.execute(it)
        }

        assertThat(command.exitCode).isEqualTo(ExitCode.Compilation)
        val line = jsonLines<CaseFailureLine>(result.stdout).single()
        assertThat(line.exitCode).isEqualTo(ExitCode.Compilation.code)
        assertThat(line.phase).isEqualTo(CasePhase.Compilation)
    }

    @Test
    suspend fun `a warning goes to standard error and keeps the output and the exit code of the verdict`() {
        val report = fakeVerificationReport(VerificationVerdict.Passed).copy(
            warnings = listOf(ReportWarning("a queue holds nothing (root.queue)", "model.semantifyr:5", "model::Case::queue")),
        )
        val command = VerifyingCommand {
            VerificationOutcome(report, Path("report.json"), null)
        }

        val result = command.test(listOf("-q")) {
            command.execute(it)
        }

        assertThat(command.exitCode).isEqualTo(ExitCode.Success)
        assertThat(result.stdout).isEqualTo("PASSED\n")
        assertThat(result.stderr).contains("model::Case", "model.semantifyr:5: a queue holds nothing (root.queue)")
    }
}
