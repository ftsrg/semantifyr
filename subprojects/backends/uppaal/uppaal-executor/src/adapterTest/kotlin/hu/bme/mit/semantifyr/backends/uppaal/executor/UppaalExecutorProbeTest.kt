/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.executor

import hu.bme.mit.semantifyr.executor.AvailabilityReport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Assumptions.assumeFalse
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Test
import java.io.File

class UppaalExecutorProbeTest {

    @Test
    fun `a licensed verifyta on the path verifies the probe model`() {
        val directories = System.getenv("PATH").orEmpty().split(File.pathSeparator)
        val onPath = directories.any {
            File(it, "verifyta").canExecute() || File(it, "verifyta.exe").canExecute()
        }
        assumeTrue(onPath, "verifyta is not on PATH")

        val availability = ShellBasedUppaalExecutor().checkAvailability()

        assumeFalse(availability is AvailabilityReport.Unavailable && availability.reason.contains("License"), "verifyta has no licence")
        assertThat(availability).isEqualTo(AvailabilityReport.Available)
    }
}
