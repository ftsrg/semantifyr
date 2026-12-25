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

private const val COVERAGE_RESULT_VERSION = 2

@Serializable
data class SuiteResult(
    val name: String,
    val cases: Int,
    val totals: List<Total>,
    val featurePairs: Count?,
    val steps: Count?,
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
data class CaseResult(
    val suite: String,
    val model: String,
    val name: String,
)

@Serializable
data class ElementCases(
    val element: String,
    val file: String,
    val firstLine: Int,
    val time: CoverageTime,
    val cases: List<Int>,
)

@Serializable
data class CoverageResult(
    val version: Int,
    val fingerprint: String,
    val cases: List<CaseResult>,
    val totals: List<Total>,
    val featurePairs: Count?,
    val steps: Count?,
    val suites: List<SuiteResult>,
    val files: List<FileResult>,
    val gaps: List<Gap>,
    val elementCases: List<ElementCases>,
    val uncoveredFeaturePairs: List<UncoveredFeaturePair>,
    val undecidedFeaturePairs: List<FeaturePair>,
    val uncoveredSteps: List<Step>,
    val undecidedSteps: List<Step>,
    val mutation: MutationResult?,
)

fun coverageResultOf(merged: MergedCoverage): CoverageResult {
    return CoverageResult(
        version = COVERAGE_RESULT_VERSION,
        fingerprint = merged.library.fingerprint,
        cases = merged.cases.map {
            CaseResult(it.suite, it.coverage.model, it.coverage.name)
        },
        totals = merged.totals(),
        featurePairs = featurePairTotal(merged, merged),
        steps = stepTotal(merged, merged),
        suites = merged.suites.map {
            val suite = merged.ofSuite(it)
            SuiteResult(it, suite.cases.size, suite.totals(), featurePairTotal(merged, suite), stepTotal(merged, suite))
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
                it.coverage != CoverageState.Covered
            }?.let {
                Gap(element.id, element.kind, element.name, it, element.file, element.firstLine, element.lastLine)
            }
        },
        elementCases = merged.library.elements.filter {
            it.kind != ElementKind.FeatureContent
        }.mapNotNull {
            elementCasesOrNull(merged, it)
        },
        uncoveredFeaturePairs = merged.uncoveredFeaturePairs,
        undecidedFeaturePairs = merged.undecidedFeaturePairs,
        uncoveredSteps = merged.uncoveredSteps.toList(),
        undecidedSteps = merged.undecidedSteps.toList(),
        mutation = merged.mutation?.let(::mutationResultOf),
    )
}

private fun elementCasesOrNull(merged: MergedCoverage, element: LibraryElement): ElementCases? {
    val time = merged.times.lastOrNull {
        element.countsAt(it) && merged.isCovered(element.id, it)
    } ?: return null
    val cases = merged.cases.indices.filter {
        element.id in merged.cases[it].coverage.covered[time].orEmpty()
    }
    return ElementCases(element.id, element.file, element.firstLine, time, cases)
}

private fun featurePairTotal(
    merged: MergedCoverage,
    suite: MergedCoverage,
): Count? {
    if (suite.cases.none { it.coverage.featurePairs != null }) {
        return null
    }
    val undecided = merged.featurePairs.count {
        suite.stateOf(it) == CoverageState.Undecided
    }
    return Count(suite.coveredFeaturePairs.size, undecided, merged.featurePairs.size)
}

private fun stepTotal(
    merged: MergedCoverage,
    suite: MergedCoverage,
): Count? {
    if (suite.cases.none { it.coverage.steps != null }) {
        return null
    }
    return Count(suite.coveredSteps.size, suite.undecidedSteps.size, merged.coveredSteps.size + merged.uncoveredSteps.size + merged.undecidedSteps.size)
}

fun writeCoverageResult(
    path: Path,
    result: CoverageResult,
) {
    path.writeText(Json.encodeToString(result))
}
