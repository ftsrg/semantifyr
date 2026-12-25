/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

class LibraryChangesTest {

    @TempDir
    lateinit var directory: Path

    private fun write(
        library: String,
        file: String,
        text: String,
    ) {
        directory.resolve(library).createDirectories().resolve(file).writeText(text)
    }

    @Test
    fun `a change counts the lines of code and leaves out blank lines, comments, and indentation`() {
        write("default", "Items.semantifyr", "class Item\n")
        write("window", "Items.semantifyr", "/*\n * the items\n */\n\nclass Item // of a port\n")
        write("default", "Ports.semantifyr", "class Port {\n    tran reset() {\n        inline clear()\n    }\n}\n")
        write("window", "Ports.semantifyr", "class Port {\n    tran reset() {\n        if (consumed) {\n            inline clear()\n        }\n    }\n}\n")
        write("window", "Queues.semantifyr", "class Queue\n")

        val changes = libraryChanges(directory, listOf("default", "window"))

        assertThat(changes).containsExactly(LibraryChange("window", files = 2, addedLines = 3, removedLines = 0))
    }

    @Test
    fun `a line in another place is removed and added`() {
        write("default", "Parts.semantifyr", "inline parts()\ninline state()\ninline ports()\n")
        write("window", "Parts.semantifyr", "inline state()\ninline ports()\ninline parts()\n")

        val changes = libraryChanges(directory, listOf("window"))

        assertThat(changes).containsExactly(LibraryChange("window", files = 1, addedLines = 1, removedLines = 1))
    }
}
