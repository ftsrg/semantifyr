/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class MergedMutationTest {

    private val library = libraryOf(listOf(LibraryFile("Doors.semantifyr", "1")), emptyList())

    private val mutants = listOf("open", "close", "lock", "unlock", "count").map(::mutant)

    private fun mutant(id: String): Mutant {
        return Mutant(id, MutantKind.Removed, id, id, null, "Doors.semantifyr", 1, 1)
    }

    private fun file(
        suite: String,
        contained: Set<String>,
        noticed: Set<String> = emptySet(),
        unnoticed: Set<String> = emptySet(),
        undecided: Set<String> = emptySet(),
        notCompilable: Set<String> = emptySet(),
        fingerprint: String = library.fingerprint,
        mutants: List<Mutant> = this.mutants,
    ): SuiteFile<MutationFile> {
        val case = CaseMutation("Case", "model", contained, noticed, unnoticed, undecided, notCompilable)
        return SuiteFile(Path(suite), Path(suite, MUTATION_FILE_NAME), MutationFile(fingerprint, mutants, case))
    }

    private fun merged(vararg files: SuiteFile<MutationFile>): MergedMutation {
        return checkNotNull(MergedMutation.mergeOrNull(files.toList(), library))
    }

    private fun MergedMutation.states(): Map<String, MutantState> {
        return mutants.associate {
            it.id to stateOf(it)
        }
    }

    @Test
    fun `one case that notices a mutant is enough, and one undecided case leaves it open`() {
        val merged = merged(
            file("unit", setOf("open", "close", "lock"), unnoticed = setOf("open", "close", "lock")),
            file("corpus", setOf("open", "close"), noticed = setOf("open"), undecided = setOf("close")),
        )

        assertThat(merged.states()).isEqualTo(
            mapOf(
                "open" to MutantState.Noticed,
                "close" to MutantState.Undecided,
                "lock" to MutantState.Unnoticed,
                "unlock" to MutantState.NotContained,
                "count" to MutantState.NotContained,
            ),
        )
        assertThat(merged.count()).isEqualTo(MutantCount(noticed = 1, undecided = 1, contained = 3, total = 5))
        assertThat(merged.ofSuite("unit").count()).isEqualTo(MutantCount(noticed = 0, undecided = 0, contained = 3, total = 5))
    }

    @Test
    fun `a mutant that left the run before a case is not unnoticed when the case that noticed it is missing`() {
        val states = merged(file("unit", setOf("open"), unnoticed = setOf("open")), file("unit", setOf("open"))).states()

        assertThat(states["open"]).isEqualTo(MutantState.Undecided)
    }

    @Test
    fun `a mutant that compiles in no case is not counted, and one that does in some case is`() {
        val merged = merged(
            file("unit", emptySet(), notCompilable = setOf("lock", "count")),
            file("unit", setOf("lock"), unnoticed = setOf("lock")),
        )

        assertThat(merged.notCompilable).containsExactly(mutant("count"))
        assertThat(merged.count()).isEqualTo(MutantCount(noticed = 0, undecided = 0, contained = 1, total = 4))
    }

    @Test
    fun `the result names the cases that notice a mutant`() {
        val result = mutationResultOf(merged(file("unit", setOf("open"), unnoticed = setOf("open")), file("corpus", setOf("open"), noticed = setOf("open"))))

        val open = result.mutants.first()
        assertThat(open.containedIn).isEqualTo(2)
        assertThat(open.noticedBy.map { result.cases[it].suite }).containsExactly("corpus")
        assertThat(result.suites.map { it.count.noticed }).containsExactly(0, 1)
    }

    @Test
    fun `mutants of another library, or of a run with other options, are refused`() {
        for (other in listOf(file("corpus", emptySet(), fingerprint = "other"), file("corpus", emptySet(), mutants = mutants.take(1)))) {
            assertThatThrownBy {
                merged(file("unit", emptySet()), other)
            }.isInstanceOf(CoverageException::class.java).hasMessageContaining("corpus")
        }
    }
}
