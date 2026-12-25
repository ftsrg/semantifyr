/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.benchmark.ContextSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

const val DEFAULT_LIBRARY = "default"

private val COMMENT = Regex("""(?s:/\*.*?\*/)|//[^\n]*""")

@Serializable
data class LibraryChange(
    val library: String,
    val files: Int,
    val addedLines: Int,
    val removedLines: Int,
)

class LibraryChanges(
    private val changes: List<LibraryChange>,
) : ContextSource<List<LibraryChange>>("libraryChanges", ListSerializer(LibraryChange.serializer())) {
    override fun record(): List<LibraryChange> {
        return changes
    }
}

fun libraryChanges(libraries: Path, names: List<String>): List<LibraryChange> {
    return names.filter {
        it != DEFAULT_LIBRARY
    }.map {
        libraryChange(it, libraries.resolve(DEFAULT_LIBRARY), libraries.resolve(it))
    }
}

private fun libraryChange(
    name: String,
    default: Path,
    variant: Path,
): LibraryChange {
    val files = (default.listDirectoryEntries() + variant.listDirectoryEntries()).map {
        it.name
    }.distinct()
    var changedFiles = 0
    var addedLines = 0
    var removedLines = 0
    for (file in files) {
        val before = codeLines(default.resolve(file))
        val after = codeLines(variant.resolve(file))
        val kept = keptLines(before, after)
        if (kept < before.size || kept < after.size) {
            changedFiles += 1
        }
        addedLines += after.size - kept
        removedLines += before.size - kept
    }
    return LibraryChange(name, changedFiles, addedLines, removedLines)
}

private fun codeLines(file: Path): List<String> {
    if (!file.exists()) {
        return emptyList()
    }
    return file.readText().replace(COMMENT, "").lines().map {
        it.trim()
    }.filter {
        it.isNotEmpty()
    }
}

// the length of the longest common subsequence, the lines that a shortest diff keeps
private fun keptLines(before: List<String>, after: List<String>): Int {
    val kept = Array(before.size + 1) {
        IntArray(after.size + 1)
    }
    for (row in before.indices) {
        for (column in after.indices) {
            kept[row + 1][column + 1] = if (before[row] == after[column]) {
                kept[row][column] + 1
            } else {
                maxOf(kept[row][column + 1], kept[row + 1][column])
            }
        }
    }
    return kept[before.size][after.size]
}
