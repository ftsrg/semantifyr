/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.execution

import java.io.File

fun prepareOutputFiles(
    logFile: File?,
    errorFile: File?,
) {
    logFile?.ensureExists()
    errorFile?.ensureExists()
}

fun File.ensureExists(): File {
    parentFile?.mkdirs()
    createNewFile()
    return this
}

private const val FAILURE_CAUSE_LINES = 3

fun exitFailure(
    tool: String,
    exitCode: Int,
    cause: String?,
): String {
    if (cause == null) {
        return "$tool exited with code $exitCode"
    }
    return "$tool exited with code $exitCode: $cause"
}

fun failureCause(errorFile: File): String? {
    if (!errorFile.exists()) {
        return null
    }
    val lines = errorFile.useLines { lines ->
        lines.map {
            it.trim()
        }.filter {
            it.isNotEmpty() && !it.startsWith("WARNING:")
        }.toList()
    }
    if (lines.isEmpty()) {
        return null
    }
    return lines.takeLast(FAILURE_CAUSE_LINES).joinToString("; ")
}
