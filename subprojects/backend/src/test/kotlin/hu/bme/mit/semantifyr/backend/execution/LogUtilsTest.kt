/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.execution

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LogUtilsTest {

    @TempDir
    lateinit var temporaryDirectory: File

    private fun errorFile(text: String): File {
        return temporaryDirectory.resolve("tool.err").apply {
            writeText(text)
        }
    }

    @Test
    fun `the cause is the last three lines of the error file that are neither blank nor warnings`() {
        val file = errorFile(
            """
                first
                second

                WARNING: A restricted method in java.lang.System has been called
                third
                fourth
                WARNING: Use --enable-native-access=ALL-UNNAMED to avoid a warning
            """.trimIndent(),
        )

        assertThat(failureCause(file)).isEqualTo("second; third; fourth")
    }

    @Test
    fun `an error file of warnings and blank lines gives no cause`() {
        val file = errorFile(
            """
                WARNING: A restricted method in java.lang.System has been called

                WARNING: Use --enable-native-access=ALL-UNNAMED to avoid a warning
            """.trimIndent(),
        )

        assertThat(failureCause(file)).isNull()
    }

    @Test
    fun `a missing error file gives no cause`() {
        assertThat(failureCause(temporaryDirectory.resolve("absent.err"))).isNull()
    }
}
