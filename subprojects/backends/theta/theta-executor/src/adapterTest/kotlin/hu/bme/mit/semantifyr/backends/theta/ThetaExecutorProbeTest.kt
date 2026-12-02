/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta

import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import hu.bme.mit.semantifyr.backends.theta.execution.ShellBasedThetaXstsExecutor
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

class ThetaExecutorProbeTest {

    @Test
    fun `the probe finds a theta-xsts-cli on the path`() {
        val directories = System.getenv("PATH").orEmpty().split(File.pathSeparator)
        val onPath = directories.any {
            File(it, "theta-xsts-cli").canExecute() || File(it, "theta-xsts-cli.bat").canExecute()
        }
        assumeTrue(onPath, "theta-xsts-cli is not on PATH")

        assertThat(ShellBasedThetaXstsExecutor().availability()).isEqualTo(AvailabilityReport.Available)
    }
}
