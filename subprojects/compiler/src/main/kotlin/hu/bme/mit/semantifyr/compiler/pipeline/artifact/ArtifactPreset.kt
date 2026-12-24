/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.artifact

enum class ArtifactPreset(
    val wireName: String,
    val config: ArtifactConfig,
) {
    None("none", ArtifactConfig.NONE),
    All("all", ArtifactConfig.ALL),
    Debug("debug", ArtifactConfig.DEBUG),
    ;

    companion object {
        fun byWireNameOrNull(wireName: String): ArtifactPreset? {
            return entries.firstOrNull {
                it.wireName == wireName
            }
        }
    }
}
