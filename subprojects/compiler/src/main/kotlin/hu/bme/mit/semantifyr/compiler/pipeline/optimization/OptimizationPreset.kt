/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.optimization

enum class OptimizationPreset(
    val wireName: String,
    val config: OptimizationConfig,
) {
    None("none", OptimizationConfig.NONE),
    All("all", OptimizationConfig.ALL),
    ;

    companion object {
        fun byWireNameOrNull(wireName: String): OptimizationPreset? {
            return entries.firstOrNull {
                it.wireName == wireName
            }
        }
    }
}
