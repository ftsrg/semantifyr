/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.verification

import hu.bme.mit.semantifyr.backend.BackendConfig
import hu.bme.mit.semantifyr.backend.SoundnessDirection

enum class UppaalConfig(
    override val id: String,
    search: String,
) : BackendConfig {
    Default(
        id = "default",
        search = "",
    ),
    DepthFirst(
        id = "depth-first",
        search = "-o 1",
    ),
    RandomDepthFirst(
        id = "random-depth-first",
        search = "-o 2",
    ),
    OverApproximation(
        id = "over-approximation",
        search = "-A",
    ),
    UnderApproximation(
        id = "under-approximation",
        search = "-Z",
    ),
    UnderApproximationLarge(
        id = "under-approximation-large",
        search = "-Z -H 27",
    ),
    AggressiveInclusion(
        id = "aggressive-inclusion",
        search = "-S 2",
    ),
    ;

    val parameters = "-t 1 $search".trim()

    override val soundness = if ("-A" in search.split(" ")) {
        SoundnessDirection.OverApproximating
    } else {
        SoundnessDirection.UnderApproximating
    }
}
