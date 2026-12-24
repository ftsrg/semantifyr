/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class MutantKind(
    val wireName: String,
) {
    @SerialName("removed")
    Removed("removed"),

    @SerialName("removed-branch")
    RemovedBranch("removed-branch"),

    @SerialName("true")
    True("true"),

    @SerialName("false")
    False("false"),

    @SerialName("operator")
    Operator("operator"),

    @SerialName("swapped")
    Swapped("swapped"),
}

@Serializable
data class Mutant(
    val id: String,
    val kind: MutantKind,
    val element: String,
    val text: String,
    val replacement: String? = null,
    val file: String,
    val firstLine: Int,
    val lastLine: Int,
)

@Serializable
data class CaseMutation(
    val name: String,
    val model: String,
    val contained: Set<String>,
    val noticed: Set<String>,
    val unnoticed: Set<String>,
    val undecided: Set<String>,
    val notCompilable: Set<String> = emptySet(),
) {
    init {
        val answers = listOf(noticed, unnoticed, undecided)
        val answered = answers.flatten().toSet()
        require(answered.size == answers.sumOf { it.size } && contained.containsAll(answered)) {
            "Every mutant has one answer, and only a contained one has any: $name"
        }
    }
}

@Serializable
data class MutationFile(
    val version: Int,
    val fingerprint: String,
    val mutants: List<Mutant>,
    val case: CaseMutation,
) {
    constructor(fingerprint: String, mutants: List<Mutant>, case: CaseMutation) : this(MUTATION_FILE_VERSION, fingerprint, mutants, case)
}
