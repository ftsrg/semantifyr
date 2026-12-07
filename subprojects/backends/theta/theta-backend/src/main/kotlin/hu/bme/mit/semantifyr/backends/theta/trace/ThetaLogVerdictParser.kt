/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.trace

private const val FAILURE_MARKER = " occurred, message: "

class ThetaLogVerdictParser {

    fun parse(lines: Sequence<String>): ThetaVerdict? {
        return lines.firstNotNullOfOrNull {
            detectInLine(it)
        }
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
