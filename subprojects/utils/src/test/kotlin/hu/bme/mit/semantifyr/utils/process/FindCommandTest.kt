/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class FindCommandTest {

    @TempDir
    lateinit var temporaryDirectory: File

    private fun directory(name: String): File {
        return temporaryDirectory.resolve(name).apply {
            mkdirs()
        }
    }

    @Test
    fun `a command is found in a path directory under a path extension`() {
        val tools = directory("tools")
        val spin = tools.resolve("spin.EXE").apply {
            writeText("")
        }

        assertThat(findCommand("spin", directory("work"), "${directory("other")};$tools", ".COM;.EXE")).isEqualTo(spin)
    }

    @Test
    fun `a command in no path directory is not found`() {
        assertThat(findCommand("spin", directory("work"), directory("tools").path, ".COM;.EXE")).isNull()
    }

    @Test
    fun `a command given by its path is found there and not on the path`() {
        val tools = directory("tools")
        tools.resolve("spin.EXE").writeText("")
        val stub = directory("stubs").resolve("stub.CMD").apply {
            writeText("")
        }

        assertThat(findCommand(stub.path.removeSuffix(".CMD"), directory("work"), tools.path, ".EXE;.CMD")).isEqualTo(stub)
        assertThat(findCommand(directory("stubs").resolve("spin").path, directory("work"), tools.path, ".EXE;.CMD")).isNull()
    }
}
