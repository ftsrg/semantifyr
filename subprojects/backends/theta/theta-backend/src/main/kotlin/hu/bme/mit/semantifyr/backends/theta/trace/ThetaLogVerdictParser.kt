/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.trace

private const val FAILURE_MARKER = " occurred, message: "

private val SYNTAX_ERROR = Regex("""^line \d+:\d+ """)

class ThetaLogVerdictParser {

    fun parse(lines: Sequence<String>): ThetaVerdict? {
        return lines.firstNotNullOfOrNull {
            detectInLine(it)
        }
    }

    fun rejection(lines: Sequence<String>): String? {
        val messages = lines.map {
            it.trim()
        }.filter {
            SYNTAX_ERROR.containsMatchIn(it)
        }.toList()
        if (messages.isEmpty()) {
            return null
        }
        return messages.joinToString("; ")
    }

    fun failureLineOf(lines: Sequence<String>): String? {
        return lines.map {
            it.trim()
        }.firstOrNull {
            FAILURE_MARKER in it
        }
    }

    private fun detectInLine(line: String): ThetaVerdict? {
        return when {
            line.contains("SafetyResult Unsafe") -> ThetaVerdict.Unsafe
            line.contains("SafetyResult Safe") -> ThetaVerdict.Safe
            else -> null
        }
    }
}
