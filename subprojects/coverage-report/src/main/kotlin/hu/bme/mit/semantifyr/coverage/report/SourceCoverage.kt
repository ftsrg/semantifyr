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
import hu.bme.mit.semantifyr.coverage.stateOf

const val UNDECIDED = "undecided"

class LineCoverage(
    val state: ElementState,
    val note: String?,
)

class SourceCoverage(
    private val merged: MergedCoverage,
) {
    private val suites = merged.suites.associateWith(merged::ofSuite)

    private val measured = merged.library.elements.filter {
        it.kind != ElementKind.FeatureContent && merged.stateOf(it) != null
    }.groupBy {
        it.file to it.firstLine
    }

    fun lineOrNull(file: String, number: Int): LineCoverage? {
        val (branches, declared) = measured[file to number].orEmpty().partition {
            it.kind == ElementKind.Branch
        }
        val decisive = declared.minByOrNull(::stateOf) ?: return null
        val state = stateOf(decisive)
        val note = if (state.coverage != CoverageState.Covered) {
            reasonOf(decisive)
        } else {
            branchWords(branches) ?: suiteWords(decisive)
        }
        return LineCoverage(state, note)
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

    private fun branchWords(branches: List<LibraryElement>): String? {
        val (undecided, missing) = branches.filter {
            stateOf(it).coverage != CoverageState.Covered
        }.partition {
            stateOf(it) == ElementState.Undecided
        }
        val words = missing.map {
            "never ${branchWord(it.name)}"
        } + undecided.map {
            "${branchWord(it.name)} $UNDECIDED"
        }
        return words.joinToString().ifEmpty {
            null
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

    private fun suiteWords(element: LibraryElement): String? {
        return suiteWords(
            suites.mapValues { (_, suite) ->
                suite.stateOf(element)?.coverage ?: CoverageState.Covered
            },
        )
    }
}
