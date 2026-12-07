/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.trace

private const val OUT_OF_MEMORY = "Out of memory."
private val FAILURE = Regex("\\[error]|: parser error : |^EXCEPTION: |^Options error: |^Error reading |^verifyta: |licen[cs]e", RegexOption.IGNORE_CASE)
private val OUT_OF_RANGE_ASSIGNMENT = Regex("Assignment of value '(-?\\d+)' to variable '([^']+)' is out of range")

class UppaalOutOfRangeAssignment(
    val variable: String,
    val value: String,
)

class UppaalLogVerdictParser {

    fun parse(lines: Sequence<String>): UppaalVerdict? {
        return lines.firstNotNullOfOrNull {
            detectInLine(it.trim())
        }
    }

    fun parseOutOfRangeAssignment(errorLines: Sequence<String>): UppaalOutOfRangeAssignment? {
        return errorLines.firstNotNullOfOrNull {
            OUT_OF_RANGE_ASSIGNMENT.find(it)
        }?.let {
            UppaalOutOfRangeAssignment(variable = it.groupValues[2], value = it.groupValues[1])
        }
    }

    fun rejection(lines: Sequence<String>): String? {
        val messages = lines.map {
            it.trim()
        }.filter {
            "[error]" in it || it.contains("license", ignoreCase = true)
        }.toList()
        if (messages.isEmpty()) {
            return null
        }
        return messages.joinToString("; ")
    }

    // verifyta overwrites its progress line in place, so its out-of-memory message ends that line
    fun failureLineOf(lines: Sequence<String>): String? {
        return lines.map {
            it.trim()
        }.firstNotNullOfOrNull {
            when {
                it.endsWith(OUT_OF_MEMORY) -> OUT_OF_MEMORY
                FAILURE.containsMatchIn(it) -> it
                else -> null
            }
        }
    }

    private fun detectInLine(trimmedLine: String): UppaalVerdict? {
        return when {
            trimmedLine.contains("Formula is NOT satisfied", ignoreCase = true) -> UppaalVerdict.Unsatisfied
            trimmedLine.contains("Property is NOT satisfied", ignoreCase = true) -> UppaalVerdict.Unsatisfied
            trimmedLine.contains("Formula is satisfied", ignoreCase = true) -> UppaalVerdict.Satisfied
            trimmedLine.contains("Property is satisfied", ignoreCase = true) -> UppaalVerdict.Satisfied
            else -> null
        }
    }
}
