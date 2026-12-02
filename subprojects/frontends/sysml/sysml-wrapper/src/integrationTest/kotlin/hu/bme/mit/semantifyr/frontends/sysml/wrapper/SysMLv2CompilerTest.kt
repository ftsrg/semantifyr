/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.wrapper

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

class SysMLv2CompilerTest {

    @TempDir
    lateinit var temporaryDirectory: Path

    private val workspace: Path
        get() = temporaryDirectory.resolve("workspace")

    private val cacheDirectory: Path
        get() = temporaryDirectory.resolve("cache")

    private fun writeModel(name: String, content: String): Path {
        val model = workspace.resolve(name)
        Files.createDirectories(model.parent)
        return Files.writeString(model, content)
    }

    private fun cacheEntries(): List<Path> {
        if (!Files.exists(cacheDirectory)) {
            return emptyList()
        }
        Files.walk(cacheDirectory).use { walk ->
            return walk.filter {
                Files.isRegularFile(it)
            }.toList()
        }
    }

    @Test
    fun `cache entry is shared across instances until a file of the workspace changes`() {
        val model = writeModel("checks/door.sysml", "part def Door;\n")

        SysMLv2Compiler(cacheDirectory).compile(model, workspace, temporaryDirectory.resolve("first.semantifyr"))
        val entry = cacheEntries().single {
            it.toString().endsWith(".semantifyr")
        }
        Files.writeString(entry, "cached")

        val second = SysMLv2Compiler(cacheDirectory).compile(model, workspace, temporaryDirectory.resolve("second.semantifyr"))
        assertThat(second).hasContent("cached")

        writeModel("definitions/window.sysml", "part def Window;\n")
        val third = SysMLv2Compiler(cacheDirectory).compile(model, workspace, temporaryDirectory.resolve("third.semantifyr"))
        assertThat(Files.readString(third)).contains("class Door")
        assertThat(nameMapPath(third)).isRegularFile()
        assertThat(cacheEntries()).hasSize(4)
    }

    @Test
    fun `models of one name in two directories of a workspace are cached apart`() {
        val door = writeModel("north/entrance.sysml", "part def Door;\n")
        val gate = writeModel("south/entrance.sysml", "part def Gate;\n")
        val compiler = SysMLv2Compiler(cacheDirectory)

        compiler.compile(door, workspace, temporaryDirectory.resolve("door.semantifyr"))
        val compiled = compiler.compile(gate, workspace, temporaryDirectory.resolve("gate.semantifyr"))

        assertThat(Files.readString(compiled)).contains("class Gate")
    }

    @Test
    fun `failed compilation leaves no cache entry`() {
        val model = writeModel("broken.sysml", "part def Door {\n")

        assertThatThrownBy {
            SysMLv2Compiler(cacheDirectory).compile(model, workspace, temporaryDirectory.resolve("broken.semantifyr"))
        }.isInstanceOf(IllegalStateException::class.java)
        assertThat(cacheEntries()).isEmpty()
    }
}
