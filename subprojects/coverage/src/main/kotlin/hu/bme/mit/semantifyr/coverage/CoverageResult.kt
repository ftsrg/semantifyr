/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.nio.file.Path
import kotlin.io.path.writeText

const val COVERAGE_RESULT_VERSION = 1

@Serializable
data class PairTotal(
    val covered: Int,
    val unknown: Int,
    val total: Int,
)

@Serializable
data class SuiteResult(
    val name: String,
    val cases: Int,
    val totals: List<Total>,
    val combinations: PairTotal?,
    val steps: PairTotal?,
)

@Serializable
data class FileResult(
    val path: String,
    val totals: List<Total>,
)

@Serializable
data class Gap(
    val element: String,
    val kind: ElementKind,
    val name: String,
    val state: ElementState,
    val file: String,
    val firstLine: Int,
    val lastLine: Int,
)

@Serializable
data class CoverageResult(
    val version: Int,
    val fingerprint: String,
    val cases: Int,
    val totals: List<Total>,
    val combinations: PairTotal?,
    val steps: PairTotal?,
    val suites: List<SuiteResult>,
    val files: List<FileResult>,
    val gaps: List<Gap>,
    val openCombinations: List<Combination>,
    val openSteps: List<Step>,
    val undecidedSteps: List<Step>,
)

fun coverageResultOf(merged: MergedCoverage): CoverageResult {
    return CoverageResult(
        version = COVERAGE_RESULT_VERSION,
        fingerprint = merged.library.fingerprint,
        cases = merged.cases.size,
        totals = merged.totals(),
        combinations = combinationTotal(merged, merged),
        steps = stepTotal(merged, merged),
        suites = merged.suites.map {
            val suite = merged.ofSuite(it)
            SuiteResult(it, suite.cases.size, suite.totals(), combinationTotal(merged, suite), stepTotal(merged, suite))
        },
        files = merged.library.files.map { file ->
            FileResult(
                file.path,
                merged.totals(
                    merged.library.elements.filter {
                        it.file == file.path
                    },
                ),
            )
        },
        gaps = merged.library.elements.mapNotNull { element ->
            merged.stateOf(element)?.takeIf {
                it.isGap
            }?.let {
                Gap(element.id, element.kind, element.name, it, element.file, element.firstLine, element.lastLine)
            }
        },
        openCombinations = merged.openCombinations.toList(),
        openSteps = merged.openSteps.toList(),
        undecidedSteps = merged.undecidedSteps.toList(),
    )
}

private fun combinationTotal(
    merged: MergedCoverage,
    suite: MergedCoverage,
): PairTotal? {
    if (suite.cases.none { it.coverage.combinations != null }) {
        return null
    }
    return PairTotal(suite.coveredCombinations.size, 0, merged.coveredCombinations.size + merged.openCombinations.size)
}

private fun stepTotal(
    merged: MergedCoverage,
    suite: MergedCoverage,
): PairTotal? {
    if (suite.cases.none { it.coverage.steps != null }) {
        return null
    }
    return PairTotal(suite.coveredSteps.size, suite.undecidedSteps.size, merged.coveredSteps.size + merged.openSteps.size + merged.undecidedSteps.size)
}

fun writeCoverageResult(
    path: Path,
    result: CoverageResult,
) {
    path.writeText(Json.encodeToString(result))
}
