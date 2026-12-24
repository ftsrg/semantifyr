/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.io.path.name

class RecordedCase(
    val suite: String,
    val coverage: CaseCoverage,
)

enum class CoverageState {
    Covered,
    Uncovered,
    Undecided,
}

@Serializable
data class Count(
    val covered: Int,
    val unknown: Int,
    val total: Int,
)

@Serializable
data class Total(
    val kind: ElementKind,
    val time: CoverageTime,
    val count: Count,
)

@Serializable
enum class FeaturePairKind {
    @SerialName("present")
    Present,

    @SerialName("empty")
    Empty,

    @SerialName("common")
    Common,
}

@Serializable
data class UncoveredFeaturePair(
    val first: String,
    val second: String,
    val kind: FeaturePairKind,
)

private val emptyContents = setOf(
    FeatureContent.NOTHING,
    FeatureContent.NONE,
    FeatureContent.NOT_REDEFINED,
)

class MergedCoverage(
    val library: Library,
    val cases: List<RecordedCase>,
    val times: List<CoverageTime> = CoverageTime.entries.filter { time ->
        cases.any {
            time in it.coverage.covered
        }
    },
    val mutation: MergedMutation? = null,
) {
    private val byId = library.elements.associateBy {
        it.id
    }

    private val covered = CoverageTime.entries.associateWith { time ->
        cases.flatMapTo(mutableSetOf()) {
            it.coverage.covered[time].orEmpty()
        }
    }

    private val classesOfContents = buildMap<String, MutableSet<String>> {
        for (element in library.elements) {
            for (content in element.featureContents) {
                getOrPut(content, ::mutableSetOf) += element.id
            }
        }
    }

    private val classesWithOpenPairs = cases.filter {
        it.coverage.featurePairs == null
    }.flatMapTo(mutableSetOf()) {
        it.coverage.covered[CoverageTime.Static].orEmpty()
    }

    // a case that stopped at an earlier time leaves open how far what it covers there gets
    private val undecided = CoverageTime.entries.associateWith { time ->
        val pending = cases.filter {
            time !in it.coverage.covered
        }.flatMapTo(mutableSetOf()) {
            it.coverage.covered.maxByOrNull { recorded ->
                recorded.key
            }?.value.orEmpty()
        }
        val unknown = cases.filter {
            time == CoverageTime.VerificationTime
        }.flatMapTo(mutableSetOf()) {
            it.coverage.unknown
        }
        library.elements.filter {
            it.countsAt(time) && (it.id in unknown || it.id in pending || (it.kind == ElementKind.Branch && it.owner in pending) || classesWith(it.id).any(pending::contains))
        }.mapTo(mutableSetOf()) {
            it.id
        } - covered.getValue(time)
    }

    val suites = (cases.map(RecordedCase::suite) + mutation?.cases.orEmpty().map(MutatedCase::suite)).distinct()

    val coveredFeaturePairs = cases.flatMapTo(mutableSetOf()) {
        it.coverage.featurePairs.orEmpty()
    }

    val featurePairs = coveredFeaturePairs + library.elements.flatMap { element ->
        val seen = element.featureContents.map(::elementOf).filter {
            isCovered(it.id, CoverageTime.CompileTime)
        }
        seen.flatMapIndexed { index, content ->
            seen.drop(index + 1).filter {
                it.family != content.family
            }.map {
                FeaturePair.of(content.id, it.id)
            }
        }
    }

    val undecidedFeaturePairs = featurePairs.filter {
        stateOf(it) == CoverageState.Undecided
    }

    val uncoveredFeaturePairs = featurePairs.filter {
        stateOf(it) == CoverageState.Uncovered
    }.map {
        UncoveredFeaturePair(it.first, it.second, kindOf(elementOf(it.first), elementOf(it.second)))
    }

    private fun kindOf(first: LibraryElement, second: LibraryElement): FeaturePairKind {
        val contents = listOf(first, second)
        return when {
            contents.all { casesCovering(it.id, CoverageTime.CompileTime).size * 2 > cases.size } -> FeaturePairKind.Common
            contents.any { it.name in emptyContents } -> FeaturePairKind.Empty
            else -> FeaturePairKind.Present
        }
    }

    val coveredSteps = cases.flatMapTo(mutableSetOf()) {
        it.coverage.steps?.covered.orEmpty()
    }

    val undecidedSteps = cases.flatMapTo(mutableSetOf()) {
        it.coverage.steps?.unknown.orEmpty()
    } - coveredSteps

    val uncoveredSteps = cases.flatMapTo(mutableSetOf()) {
        it.coverage.steps?.possible.orEmpty()
    } - coveredSteps - undecidedSteps

    fun elementOf(id: String): LibraryElement {
        return byId.getValue(id)
    }

    fun withOwners(element: LibraryElement): Sequence<LibraryElement> {
        return generateSequence(element) { inner ->
            inner.owner?.let(::elementOf)
        }
    }

    fun classesWith(content: String): Set<String> {
        return classesOfContents[content].orEmpty()
    }

    fun isCovered(element: String, time: CoverageTime): Boolean {
        return element in covered.getValue(time)
    }

    fun isUndecided(element: String, time: CoverageTime): Boolean {
        return element in undecided.getValue(time)
    }

    fun stateOf(featurePair: FeaturePair): CoverageState {
        val classes = classesWith(featurePair.first).intersect(classesWith(featurePair.second))
        return when {
            featurePair in coveredFeaturePairs -> CoverageState.Covered
            classes.any(classesWithOpenPairs::contains) -> CoverageState.Undecided
            else -> CoverageState.Uncovered
        }
    }

    fun casesCovering(element: String, time: CoverageTime): List<RecordedCase> {
        return cases.filter {
            element in it.coverage.covered[time].orEmpty()
        }
    }

    fun ofSuite(suite: String): MergedCoverage {
        return MergedCoverage(
            library,
            cases.filter {
                it.suite == suite
            },
            times,
            mutation?.ofSuite(suite),
        )
    }

    fun totals(elements: List<LibraryElement> = library.elements): List<Total> {
        return ElementKind.entries.flatMap { kind ->
            times.mapNotNull { time ->
                val counted = elements.filter {
                    it.kind == kind && it.countsAt(time)
                }
                if (counted.isEmpty()) {
                    null
                } else {
                    val covered = counted.count {
                        isCovered(it.id, time)
                    }
                    val undecided = counted.count {
                        isUndecided(it.id, time)
                    }
                    Total(kind, time, Count(covered, undecided, counted.size))
                }
            }
        }
    }

    companion object {
        fun merge(files: List<SuiteFile<CoverageFile>>, mutationFiles: List<SuiteFile<MutationFile>> = emptyList()): MergedCoverage {
            val first = files.firstOrNull() ?: throw CoverageException("There is no coverage file to merge.")
            val library = first.file.library
            for (other in files) {
                if (other.file.library.fingerprint != library.fingerprint) {
                    throw CoverageException(
                        "The files cover different libraries: ${first.path} has the fingerprint ${library.fingerprint}, and ${other.path} has ${other.file.library.fingerprint}.",
                    )
                }
                if (other.file.library != library) {
                    throw CoverageException("${first.path} and ${other.path} list different elements of the same library, so different versions of Semantifyr recorded them.")
                }
            }
            return MergedCoverage(
                library,
                files.map {
                    RecordedCase(it.suite.name, it.file.case)
                },
                mutation = MergedMutation.mergeOrNull(mutationFiles, library),
            )
        }
    }
}
