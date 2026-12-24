/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// the order matters: a line shows the first of its elements' states
@Serializable
enum class ElementState(
    val coverage: CoverageState,
) {
    @SerialName("not-reachable")
    NotReachable(CoverageState.Uncovered),

    @SerialName("not-compiled")
    NotCompiled(CoverageState.Uncovered),

    @SerialName("not-run")
    NotRun(CoverageState.Uncovered),

    @SerialName("undecided")
    Undecided(CoverageState.Undecided),

    @SerialName("reachable")
    Reachable(CoverageState.Covered),

    @SerialName("compiled")
    Compiled(CoverageState.Covered),

    @SerialName("run")
    Run(CoverageState.Covered),
}

fun MergedCoverage.stateOf(element: LibraryElement): ElementState? {
    val counted = times.filter {
        element.countsAt(it)
    }
    val missing = counted.firstOrNull {
        !isCovered(element.id, it)
    }
    if (missing != null && isUndecided(element.id, missing)) {
        return ElementState.Undecided
    }
    return when (missing) {
        CoverageTime.Static -> ElementState.NotReachable
        CoverageTime.CompileTime -> ElementState.NotCompiled
        CoverageTime.VerificationTime -> ElementState.NotRun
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

fun MergedCoverage.coverageOf(element: LibraryElement): CoverageState {
    return stateOf(element)?.coverage ?: CoverageState.Covered
}

fun MergedCoverage.coverageOfBranch(branch: LibraryElement): CoverageState {
    val operation = elementOf(checkNotNull(branch.owner))
    return if (coverageOf(operation) == CoverageState.Covered) {
        coverageOf(branch)
    } else {
        CoverageState.Covered
    }
}
