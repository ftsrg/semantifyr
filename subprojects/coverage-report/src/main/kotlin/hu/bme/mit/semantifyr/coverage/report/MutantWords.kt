/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.CoverageState
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.Mutant
import hu.bme.mit.semantifyr.coverage.MutantKind

const val UNNOTICED = "unnoticed"

class MutantWords(
    private val merged: MergedCoverage,
) {
    private val suites = merged.suites.associateWith(merged::ofSuite)

    private val mutants = merged.mutation?.mutants.orEmpty().groupBy {
        it.file to it.firstLine
    }

    fun wordsOn(file: String, number: Int): List<String> {
        return mutants[file to number].orEmpty().groupBy(::stateWordsOrNull).mapNotNull { (stateWords, alike) ->
            stateWords?.let {
                "$it if ${joined(changeWords(alike), "or")}"
            }
        }
    }

    fun isUnnoticedOn(file: String, number: Int): Boolean {
        return mutants[file to number].orEmpty().any { mutant ->
            suites.values.any {
                stateIn(it, mutant) == CoverageState.Uncovered
            }
        }
    }

    private fun stateWordsOrNull(mutant: Mutant): String? {
        return when (stateIn(merged, mutant)) {
            CoverageState.Uncovered -> UNNOTICED
            CoverageState.Undecided -> UNDECIDED
            CoverageState.Covered -> suiteWords(
                suites.mapValues { (_, suite) ->
                    stateIn(suite, mutant)
                },
                UNNOTICED,
            )
        }
    }

    private fun stateIn(coverage: MergedCoverage, mutant: Mutant): CoverageState {
        return checkNotNull(coverage.mutation).stateOf(mutant).coverage
    }

    private fun changeWords(mutants: List<Mutant>): List<String> {
        val (conditions, others) = mutants.partition {
            it.kind == MutantKind.True || it.kind == MutantKind.False
        }
        val fixed = conditions.groupBy {
            it.text
        }.map { (text, alike) ->
            "`$text` is ${joined(alike.map { it.kind.wireName }.distinct(), "or")}"
        }
        return others.map(::changeWords).distinct() + fixed
    }

    private fun changeWords(mutant: Mutant): String {
        return when (mutant.kind) {
            MutantKind.Removed -> "removed"
            MutantKind.RemovedBranch -> "${mutant.text} is removed"
            MutantKind.Operator -> "`${mutant.text}` is `${mutant.replacement}`"
            MutantKind.Swapped -> "swapped with the next"
            MutantKind.True, MutantKind.False -> error("A condition is worded with its other value")
        }
    }
}
