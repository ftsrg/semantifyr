/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.executor

import hu.bme.mit.semantifyr.executor.AvailabilityReport
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class ShellBasedUppaalExecutorTest {

    @Test
    fun `a verifyta that answers its version but refuses to verify for its licence is unavailable for the licence`(@TempDir directory: File) {
        val verifyta = if (System.getProperty("os.name").lowercase().contains("windows")) {
            directory.resolve("verifyta.cmd").apply {
                writeText(
                    """
                        @if "%~1"=="-v" exit /b 0
                        @echo License does not cover verifier. 1>&2
                        @exit /b 1
                    """.trimIndent().replace("\n", "\r\n") + "\r\n",
                )
            }
        } else {
            directory.resolve("verifyta").apply {
                writeText(
                    """
                        #!/bin/sh
                        if [ "${'$'}1" = -v ]; then
                            exit 0
                        fi
                        echo "License does not cover verifier." >&2
                        exit 1
                    """.trimIndent() + "\n",
                )
                setExecutable(true)
            }
        }

        val availability = ShellBasedUppaalExecutor(binaryName = verifyta.absolutePath).checkAvailability()

        assertThat(availability).isInstanceOf(AvailabilityReport.Unavailable::class.java)
        assertThat((availability as AvailabilityReport.Unavailable).reason).contains("License does not cover verifier.")
    }
}
