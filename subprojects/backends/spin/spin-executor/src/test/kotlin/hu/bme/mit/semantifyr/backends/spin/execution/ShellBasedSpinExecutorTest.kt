/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.execution

import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import hu.bme.mit.semantifyr.backends.spin.SpinExecutionSpecification
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ShellBasedSpinExecutorTest {

    private val executor = ShellBasedSpinExecutor()

    @Test
    fun `a search keeps statement merging and the depth bound goes to pan`() {
        val specification = SpinExecutionSpecification(
            workingDirectory = File("."),
            modelFileName = "model.pml",
            extraArguments = listOf("-DSAFETY"),
            maxSearchDepth = 20000,
        )

        assertThat(executor.searchArguments(specification)).containsExactly("-search", "-m20000", "-DSAFETY", "model.pml")
    }

    @Test
    fun `the state vector size goes to the compiler`() {
        val specification = SpinExecutionSpecification(
            workingDirectory = File("."),
            modelFileName = "model.pml",
            extraArguments = listOf("-DSAFETY"),
            vectorSize = 2048,
        )

        assertThat(executor.searchArguments(specification)).containsExactly("-search", "-DVECTORSZ=2048", "-DSAFETY", "model.pml")
    }

    @Test
    fun `a search without statement merging passes -o3 before -search`() {
        val specification = SpinExecutionSpecification(
            workingDirectory = File("."),
            modelFileName = "model.pml",
            extraArguments = listOf("-DSAFETY"),
            statementMerging = false,
        )

        assertThat(executor.searchArguments(specification)).containsExactly("-o3", "-search", "-DSAFETY", "model.pml")
    }

    @Test
    fun `spin that answers without its C compiler is unavailable for the missing compiler`(@TempDir directory: File) {
        val spin = if (System.getProperty("os.name").lowercase().contains("windows")) {
            directory.resolve("spin.cmd").apply {
                writeText("@exit /b 0\r\n")
            }
        } else {
            directory.resolve("spin").apply {
                writeText("#!/bin/sh\nexit 0\n")
                setExecutable(true)
            }
        }

        val executor = ShellBasedSpinExecutor(binaryName = spin.absolutePath, compilerName = "semantifyr-missing-compiler")

        val availability = executor.availability()

        assertThat(availability).isInstanceOf(AvailabilityReport.Unavailable::class.java)
        assertThat((availability as AvailabilityReport.Unavailable).reason).contains("semantifyr-missing-compiler")
    }
}
