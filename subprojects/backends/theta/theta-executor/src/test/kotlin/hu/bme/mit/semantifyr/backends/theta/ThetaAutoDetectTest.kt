/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta

import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ThetaAutoDetectTest {

    private class FakeThetaExecutor(
        private val availability: AvailabilityReport,
    ) : ThetaXstsExecutor {
        override fun availability(): AvailabilityReport {
            return availability
        }

        override suspend fun execute(thetaExecutionSpecification: ThetaExecutionSpecification): ThetaExecutionResult {
            error("not run")
        }
    }

    @Test
    fun `a shell that answers is chosen`() {
        val shell = FakeThetaExecutor(AvailabilityReport.Available)

        assertThat(ThetaXstsExecutor.autoDetect(shell, FakeThetaExecutor(AvailabilityReport.Available))).isSameAs(shell)
    }

    @Test
    fun `a shell probe that timed out falls back to Docker`() {
        val shell = FakeThetaExecutor(AvailabilityReport.Unavailable("theta-xsts-cli --version did not answer within 10s"))
        val docker = FakeThetaExecutor(AvailabilityReport.Available)

        assertThat(ThetaXstsExecutor.autoDetect(shell, docker)).isSameAs(docker)
    }

    @Test
    fun `without shell and Docker the failure names both causes`() {
        val shell = FakeThetaExecutor(AvailabilityReport.Unavailable("theta-xsts-cli is not on PATH"))
        val docker = FakeThetaExecutor(AvailabilityReport.Unavailable("no Docker daemon is reachable"))

        val failure = assertThrows<IllegalStateException> {
            ThetaXstsExecutor.autoDetect(shell, docker)
        }

        assertThat(failure.message).isEqualTo("theta-xsts-cli is not on PATH and no Docker daemon is reachable")
    }
}
