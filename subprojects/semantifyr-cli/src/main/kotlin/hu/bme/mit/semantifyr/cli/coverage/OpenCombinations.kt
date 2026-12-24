/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.coverage

import hu.bme.mit.semantifyr.coverage.Combination
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.ShapeAspect

// from the most to the least likely to be a missing test
enum class CombinationKind {
    Present,
    Empty,
    Common,
}

class OpenCombinations(
    private val merged: MergedCoverage,
) {
    private val byId = merged.library.elements.associateBy {
        it.id
    }

    private val caseCounts = merged.library.elements.filter {
        it.kind == ElementKind.Shape
    }.associate {
        it.id to merged.casesCovering(it.id, CoverageTime.CompileTime).size
    }

    private val classCounts = merged.library.elements.flatMap {
        it.shapes
    }.groupingBy {
        it
    }.eachCount()

    private val byKind = merged.openCombinations.groupBy {
        kindOf(it)
    }

    fun of(kind: CombinationKind): List<Combination> {
        return byKind[kind].orEmpty()
    }

    // the class that declares the more special of the two shapes, or the class of the instances when both are told from outside
    fun classOf(combination: Combination): String {
        val special = shapesOf(combination).filter {
            it.aspect != ShapeAspect.Referrers
        }.minByOrNull {
            classCounts.getValue(it.id)
        } ?: return classOfInstances(combination)
        return generateSequence(special) { inner ->
            inner.owner?.let {
                byId[it]
            }
        }.first {
            it.kind == ElementKind.Class
        }.id
    }

    private fun classOfInstances(combination: Combination): String {
        val instance = merged.library.elements.first {
            combination.first in it.shapes && combination.second in it.shapes
        }
        return instance.shapes.mapNotNull {
            byId.getValue(it).owner
        }.firstOrNull {
            byId.getValue(it).kind == ElementKind.Class
        } ?: instance.id
    }

    private fun kindOf(combination: Combination): CombinationKind {
        val shapes = shapesOf(combination)
        return when {
            shapes.all { caseCounts.getValue(it.id) * 2 > merged.cases.size } -> CombinationKind.Common
            shapes.any { it.name in emptyShapes } -> CombinationKind.Empty
            else -> CombinationKind.Present
        }
    }

    private fun shapesOf(combination: Combination): List<LibraryElement> {
        return listOf(byId.getValue(combination.first), byId.getValue(combination.second))
    }
}

private val emptyShapes = setOf(
    "absent",
    "none",
    "default",
)
