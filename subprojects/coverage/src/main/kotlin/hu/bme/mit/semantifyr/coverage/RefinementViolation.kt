/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

data class RefinementViolation(
    val element: String,
    val coveredAt: CoverageTime,
    val missingAt: CoverageTime,
)

fun refinementViolations(coverageFile: CoverageFile): List<RefinementViolation> {
    val covered = coverageFile.case.covered
    return covered.keys.sorted().zipWithNext().flatMap { (earlier, later) ->
        coverageFile.library.elements.filter {
            it.countsAt(earlier) && it.countsAt(later) && it.id in covered.getValue(later) && it.id !in covered.getValue(earlier)
        }.map {
            RefinementViolation(it.id, later, earlier)
        }
    }
}
