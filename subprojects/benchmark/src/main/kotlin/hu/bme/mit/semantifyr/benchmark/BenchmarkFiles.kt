/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import kotlinx.serialization.json.Json
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.writeText

val benchmarkJson = Json {
    prettyPrint = true
    encodeDefaults = true
}

fun writeAtomically(file: Path, text: String) {
    val temporaryFile = file.resolveSibling("${file.fileName}.writing")
    temporaryFile.writeText(text)
    Files.move(temporaryFile, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
}
