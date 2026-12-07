/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.executor

enum class ThetaExecutorChoice(
    val wireName: String,
) {
    Auto("auto"),
    Shell("shell"),
    Docker("docker"),
    ;

    companion object {
        fun byWireNameOrNull(wireName: String): ThetaExecutorChoice? {
            return entries.firstOrNull {
                it.wireName == wireName
            }
        }
    }
}
