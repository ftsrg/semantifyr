/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.Serializable

@Serializable
data class SuiteMutationResult(
    val name: String,
    val count: MutantCount,
)

@Serializable
data class MutantResult(
    val mutant: Mutant,
    val state: MutantState,
    val containedIn: Int,
    val noticedBy: List<Int>,
)

@Serializable
data class MutationResult(
    val cases: List<CaseResult>,
    val count: MutantCount,
    val suites: List<SuiteMutationResult>,
    val mutants: List<MutantResult>,
    val notCompilable: List<Mutant>,
)

fun mutationResultOf(mutation: MergedMutation): MutationResult {
    return MutationResult(
        cases = mutation.cases.map {
            CaseResult(it.suite, it.mutation.model, it.mutation.name)
        },
        count = mutation.count(),
        suites = mutation.cases.map {
            it.suite
        }.distinct().map {
            SuiteMutationResult(it, mutation.ofSuite(it).count())
        },
        mutants = mutation.mutants.map { mutant ->
            MutantResult(
                mutant,
                mutation.stateOf(mutant),
                containedIn = mutation.cases.count {
                    mutant.id in it.mutation.contained
                },
                noticedBy = mutation.cases.indices.filter {
                    mutant.id in mutation.cases[it].mutation.noticed
                },
            )
        },
        notCompilable = mutation.notCompilable,
    )
}
