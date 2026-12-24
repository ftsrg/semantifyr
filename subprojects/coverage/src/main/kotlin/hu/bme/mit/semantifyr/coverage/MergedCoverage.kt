/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.Serializable
import java.nio.file.Path

class SuiteFile(
    val suite: String,
    val path: Path,
    val file: CoverageFile,
)

class RecordedCase(
    val suite: String,
    val coverage: CaseCoverage,
)

@Serializable
data class Total(
    val kind: ElementKind,
    val time: CoverageTime,
    val covered: Int,
    val unknown: Int,
    val total: Int,
)

class MergedCoverage(
    val library: Library,
    val cases: List<RecordedCase>,
) {
    private val families = library.elements.associate {
        it.id to it.family
    }

    private val covered = CoverageTime.entries.associateWith { time ->
        cases.flatMapTo(mutableSetOf()) {
            it.coverage.covered[time].orEmpty()
        }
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
            it.countsAt(time) && (it.id in unknown || it.id in pending || (it.decidedAt != null && it.owner in pending))
        }.mapTo(mutableSetOf()) {
            it.id
        } - covered.getValue(time)
    }

    val times = CoverageTime.entries.filter { time ->
        cases.any {
            time in it.coverage.covered
        }
    }

    val suites = cases.map {
        it.suite
    }.distinct()

    val coveredCombinations = cases.flatMapTo(mutableSetOf()) {
        it.coverage.combinations.orEmpty()
    }

    val openCombinations = library.elements.flatMap { element ->
        val seen = element.shapes.filter {
            isCovered(it, CoverageTime.CompileTime)
        }
        seen.flatMapIndexed { index, shape ->
            seen.drop(index + 1).filter {
                families[it] != families[shape]
            }.map {
                Combination.of(shape, it)
            }
        }
    }.toSet() - coveredCombinations

    val coveredSteps = cases.flatMapTo(mutableSetOf()) {
        it.coverage.steps?.covered.orEmpty()
    }

    val undecidedSteps = cases.flatMapTo(mutableSetOf()) {
        it.coverage.steps?.unknown.orEmpty()
    } - coveredSteps

    val openSteps = cases.flatMapTo(mutableSetOf()) {
        it.coverage.steps?.possible.orEmpty()
    } - coveredSteps - undecidedSteps

    fun isCovered(element: String, time: CoverageTime): Boolean {
        return element in covered.getValue(time)
    }

    fun isUndecided(element: String, time: CoverageTime): Boolean {
        return element in undecided.getValue(time)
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
                    Total(
                        kind,
                        time,
                        covered = counted.count {
                            isCovered(it.id, time)
                        },
                        unknown = counted.count {
                            isUndecided(it.id, time)
                        },
                        total = counted.size,
                    )
                }
            }
        }
    }

    companion object {
        fun merge(files: List<SuiteFile>): MergedCoverage {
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
                    RecordedCase(it.suite, it.file.case)
                },
            )
        }
    }
}
