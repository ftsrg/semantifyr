/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.verification

import hu.bme.mit.semantifyr.backend.BackendConfig
import hu.bme.mit.semantifyr.backend.SoundnessDirection

enum class SpinConfig(
    override val id: String,
    val extraArguments: List<String>,
) : BackendConfig {
    ExhaustiveDfs(
        id = "exhaustive-dfs",
        extraArguments = listOf("-a"),
    ),
    ExhaustiveBfs(
        id = "exhaustive-bfs",
        extraArguments = listOf("-bfs"),
    ),
    SafeDfs(
        id = "safe-dfs",
        extraArguments = listOf("-DSAFETY", "-DSFH"),
    ),
    FastDfs(
        id = "fast-dfs",
        extraArguments = listOf("-DSAFETY", "-DSFH", "-DNOFAIR", "-DNOBOUNDCHECK"),
    ),
    Collapse(
        id = "collapse",
        extraArguments = listOf("-a", "-DCOLLAPSE"),
    ),
    BitstateHashing(
        id = "bitstate",
        extraArguments = listOf("-a", "-DBITSTATE"),
    ),
    HashCompact(
        id = "hash-compact",
        extraArguments = listOf("-a", "-DHC"),
    ),
    ;

    override val soundness = SoundnessDirection.UnderApproximating
}
