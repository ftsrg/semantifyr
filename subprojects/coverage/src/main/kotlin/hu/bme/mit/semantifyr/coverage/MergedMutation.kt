/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.io.path.name

class MutatedCase(
    val suite: String,
    val mutation: CaseMutation,
)

@Serializable
enum class MutantState(
    val coverage: CoverageState,
) {
    @SerialName("not-contained")
    NotContained(CoverageState.Covered),

    @SerialName("noticed")
    Noticed(CoverageState.Covered),

    @SerialName("unnoticed")
    Unnoticed(CoverageState.Uncovered),

    @SerialName("undecided")
    Undecided(CoverageState.Undecided),
}

@Serializable
data class MutantCount(
    val noticed: Int,
    val undecided: Int,
    val contained: Int,
    val total: Int,
)

class MergedMutation(
    val mutants: List<Mutant>,
    val cases: List<MutatedCase>,
    val notCompilable: List<Mutant>,
) {
    private val contained = union(CaseMutation::contained)
    private val noticed = union(CaseMutation::noticed)

    // a contained mutant without an answer was noticed earlier in its run, by a case whose file may be missing here
    private val undecided = union {
        it.contained - it.noticed - it.unnoticed
    }

    private fun union(answer: (CaseMutation) -> Set<String>): Set<String> {
        return cases.flatMapTo(mutableSetOf()) {
            answer(it.mutation)
        }
    }

    fun stateOf(mutant: Mutant): MutantState {
        return when (mutant.id) {
            !in contained -> MutantState.NotContained
            in noticed -> MutantState.Noticed
            in undecided -> MutantState.Undecided
            else -> MutantState.Unnoticed
        }
    }

    fun count(): MutantCount {
        val states = mutants.groupingBy(::stateOf).eachCount()
        return MutantCount(
            noticed = states[MutantState.Noticed] ?: 0,
            undecided = states[MutantState.Undecided] ?: 0,
            contained = mutants.size - (states[MutantState.NotContained] ?: 0),
            total = mutants.size,
        )
    }

    fun ofSuite(suite: String): MergedMutation {
        return MergedMutation(
            mutants,
            cases.filter {
                it.suite == suite
            },
            notCompilable,
        )
    }

    companion object {
        fun mergeOrNull(files: List<SuiteFile<MutationFile>>, library: Library): MergedMutation? {
            val first = files.firstOrNull() ?: return null
            for (other in files) {
                if (other.file.fingerprint != library.fingerprint) {
                    throw CoverageException("${other.path} has mutants of the library ${other.file.fingerprint}, and the coverage files cover ${library.fingerprint}.")
                }
                if (other.file.mutants != first.file.mutants) {
                    throw CoverageException("${first.path} and ${other.path} list different mutants of the same library, so their runs had different options or versions of Semantifyr.")
                }
            }
            val cases = files.map {
                MutatedCase(it.suite.name, it.file.case)
            }
            val contained = cases.flatMap {
                it.mutation.contained
            }.toSet()
            val everywhereNotCompilable = cases.flatMap {
                it.mutation.notCompilable
            }.toSet() - contained
            val (notCompilable, mutants) = first.file.mutants.partition {
                it.id in everywhereNotCompilable
            }
            return MergedMutation(mutants, cases, notCompilable)
        }
    }
}
