/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// from the farthest from being tested to the nearest: a line shows the first of its elements' states
@Serializable
enum class ElementState(
    val isGap: Boolean,
) {
    @SerialName("not-reachable")
    NotReachable(true),

    @SerialName("not-compiled")
    NotCompiled(true),

    @SerialName("not-run")
    NotRun(true),

    @SerialName("undecided")
    Undecided(true),

    @SerialName("reachable")
    Reachable(false),

    @SerialName("compiled")
    Compiled(false),

    @SerialName("run")
    Run(false),
}

fun MergedCoverage.stateOf(element: LibraryElement): ElementState? {
    val counted = times.filter {
        element.countsAt(it)
    }
    val missing = counted.firstOrNull {
        !isCovered(element.id, it)
    }
    return when (missing) {
        CoverageTime.Static -> {
            ElementState.NotReachable
        }
        CoverageTime.CompileTime -> {
            ElementState.NotCompiled
        }
        CoverageTime.VerificationTime -> {
            if (isUnknown(element.id)) {
                ElementState.Undecided
            } else {
                ElementState.NotRun
            }
        }
        null -> {
            when (counted.lastOrNull()) {
                CoverageTime.Static -> ElementState.Reachable
                CoverageTime.CompileTime -> ElementState.Compiled
                CoverageTime.VerificationTime -> ElementState.Run
                null -> null
            }
        }
    }
}
