/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import java.nio.file.Path
import java.security.MessageDigest
import java.util.HexFormat
import kotlin.io.path.invariantSeparatorsPathString
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes
import kotlin.io.path.readLines
import kotlin.io.path.relativeTo

fun libraryFileOf(
    root: Path,
    file: Path,
): LibraryFile {
    return LibraryFile(file.relativeTo(root).invariantSeparatorsPathString, sha256(file.readBytes()))
}

fun libraryOf(
    files: List<LibraryFile>,
    elements: List<LibraryElement>,
): Library {
    return Library(fingerprintOf(files), files, elements)
}

fun fingerprintOf(files: List<LibraryFile>): String {
    val listing = files.sortedBy {
        it.path
    }.joinToString("\n") {
        "${it.hash} ${it.path}"
    }
    return sha256(listing.encodeToByteArray())
}

fun readLibrarySource(
    root: Path,
    library: Library,
): Map<String, List<String>> {
    val files = library.files.map {
        root.resolve(it.path)
    }
    val fingerprint = fingerprintOf(
        files.filter {
            it.isRegularFile()
        }.map {
            libraryFileOf(root, it)
        },
    )
    if (fingerprint != library.fingerprint) {
        throw CoverageException("The library in $root has the fingerprint $fingerprint, and the files cover ${library.fingerprint}.")
    }
    return library.files.zip(files).associate { (file, path) ->
        file.path to path.readLines()
    }
}

private fun sha256(bytes: ByteArray): String {
    return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))
}
