/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.testing.test
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.io.IOException

class CaseVerificationTest {

    private class VerifyingCommand(
        private val verify: suspend () -> VerificationOutcome,
    ) : SuspendingCliktCommand("verify") {
        private val output by verifyOutputOption()

        var exitCode: ExitCode? = null

        override suspend fun run() {
            exitCode = verifyCase(output, "model::Case", verify = verify)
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
}
