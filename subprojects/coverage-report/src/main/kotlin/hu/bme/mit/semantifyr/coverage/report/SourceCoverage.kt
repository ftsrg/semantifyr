/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.BranchName
import hu.bme.mit.semantifyr.coverage.CoverageState
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.FeatureContent
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.coverageOf
import hu.bme.mit.semantifyr.coverage.coverageOfBranch
import hu.bme.mit.semantifyr.coverage.stateOf

const val UNDECIDED = "undecided"

class LineCoverage(
    val state: ElementState?,
    val note: String?,
    val hasUnnoticedMutant: Boolean,
)

class SourceCoverage(
    private val merged: MergedCoverage,
) {
    private val suites = merged.suites.associateWith(merged::ofSuite)

    private val mutantWords = MutantWords(merged)

    private val measured = merged.library.elements.filter {
        it.kind != ElementKind.FeatureContent && merged.stateOf(it) != null
    }.groupBy {
        it.file to it.firstLine
    }

    fun lineOrNull(file: String, number: Int): LineCoverage? {
        val ofMutants = mutantWords.wordsOn(file, number)
        val (branches, declared) = measured[file to number].orEmpty().partition {
            it.kind == ElementKind.Branch
        }
        val decisive = declared.minByOrNull(::stateOf)
        if (decisive == null && ofMutants.isEmpty()) {
            return null
        }
        val state = decisive?.let(::stateOf)
        val words = listOfNotNull(decisive?.let(::ownWordsOrNull)) + branches.mapNotNull(::branchWordsOrNull) + ofMutants
        val note = words.joinToString().ifEmpty {
            null
        }
        return LineCoverage(state, note, mutantWords.isUnnoticedOn(file, number))
    }

    private fun ownWordsOrNull(element: LibraryElement): String? {
        return if (stateOf(element).coverage == CoverageState.Covered) {
            suiteWords(element, MergedCoverage::coverageOf)
        } else {
            reasonOf(element)
        }
    }

    private fun stateOf(element: LibraryElement): ElementState {
        return checkNotNull(merged.stateOf(element))
    }

    private fun reasonOf(element: LibraryElement): String? {
        val state = stateOf(element)
        val owner = element.owner?.let(merged::elementOf)
        return when {
            owner?.kind == ElementKind.Class && merged.stateOf(owner) == state -> null
            state == ElementState.Undecided -> UNDECIDED
            element.kind == ElementKind.Class -> "no instances"
            element.kind == ElementKind.Feature -> "holds nothing"
            state == ElementState.NotReachable -> "never called"
            state == ElementState.NotCompiled -> "not inlined"
            else -> "never runs"
        }
    }

    private fun branchWordsOrNull(branch: LibraryElement): String? {
        val word = branchWord(branch.name)
        return when (merged.coverageOfBranch(branch)) {
            CoverageState.Uncovered -> "never $word"
            CoverageState.Undecided -> "$word $UNDECIDED"
            CoverageState.Covered -> suiteWords(branch, MergedCoverage::coverageOfBranch)?.let {
                "$word $it"
            }
        }
    }

    private fun branchWord(name: String): String {
        return when (name) {
            BranchName.THEN -> "true"
            BranchName.ELSE -> "false"
            BranchName.AN_ELEMENT -> "entered"
            FeatureContent.NONE -> "empty"
            FeatureContent.ONE -> "one element"
            FeatureContent.SEVERAL -> "several elements"
            BranchName.FIRST_ELEMENT -> "the first element"
            BranchName.LATER_ELEMENT -> "a later element"
            else -> name
        }
    }

    private fun suiteWords(element: LibraryElement, coverageIn: MergedCoverage.(LibraryElement) -> CoverageState): String? {
        return suiteWords(
            suites.mapValues { (_, suite) ->
                suite.coverageIn(element)
            },
        )
    }
}
