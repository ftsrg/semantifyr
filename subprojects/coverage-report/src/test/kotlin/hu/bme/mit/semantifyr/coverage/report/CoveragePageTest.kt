/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.coverage.CaseMutation
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.MergedMutation
import hu.bme.mit.semantifyr.coverage.Mutant
import hu.bme.mit.semantifyr.coverage.MutantKind
import hu.bme.mit.semantifyr.coverage.MutatedCase
import hu.bme.mit.semantifyr.coverage.RecordedCase
import hu.bme.mit.semantifyr.coverage.classCoveragesOf
import hu.bme.mit.semantifyr.coverage.readLibrarySource
import hu.bme.mit.semantifyr.coverage.readSuites
import hu.bme.mit.semantifyr.coverage.recording.CoverageConfiguration
import hu.bme.mit.semantifyr.coverage.recording.SmallLibrary
import hu.bme.mit.semantifyr.coverage.recording.scriptedResult
import hu.bme.mit.semantifyr.coverage.recording.verdictThenRounds
import hu.bme.mit.semantifyr.coverage.recording.witnessWithoutBranches
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

class CoveragePageTest {

    @TempDir
    lateinit var directory: Path

    private lateinit var sources: Map<String, List<String>>

    private suspend fun recorded(vararg cases: String): MergedCoverage {
        val lamps = SmallLibrary(directory)
        val files = cases.map {
            val portfolio = verdictThenRounds(
                VerificationVerdict.Passed,
                ::witnessWithoutBranches,
                {
                    scriptedResult(VerificationVerdict.Failed)
                },
            )
            lamps.record(it, portfolio, CoverageConfiguration(CoverageTime.VerificationTime)).outcome.reportPath.resolveSibling("coverage.json")
        }
        val merged = MergedCoverage.merge(readSuites(listOf(files.first().parent.parent)).coverage)
        sources = readLibrarySource(lamps.folder, merged.library)
        return merged
    }

    @Test
    suspend fun `a line has the state its elements reach`() {
        val source = SourceCoverage(recorded("BurningCase", "TwoLampsCase"))
        val (file, lines) = sources.entries.single()

        fun stateOf(text: String): ElementState? {
            return source.lineOrNull(
                file,
                lines.indexOfFirst {
                    text in it
                } + 1,
            )?.state
        }
        assertThat(stateOf("tran neverCalled")).isEqualTo(ElementState.NotReachable)
        assertThat(stateOf("hours := hours + 1")).isEqualTo(ElementState.NotRun)
        assertThat(stateOf("prop isLit")).isEqualTo(ElementState.Compiled)
        assertThat(stateOf("inline press()")).isEqualTo(ElementState.Run)
        assertThat(stateOf("abstract class")).isNull()
        assertThat(stateOf("SPDX")).isNull()
    }

    @Test
    suspend fun `a line tells every branch that is counted, in any suite`() {
        val recorded = recorded("BurningCase", "UnpluggedCase", "MeteringCase")
        val merged = MergedCoverage(
            recorded.library,
            recorded.cases.mapIndexed { index, case ->
                RecordedCase("suite $index", case.coverage)
            },
        )
        val source = SourceCoverage(merged)
        val counted = classCoveragesOf(merged).flatMap {
            it.branches
        }.groupBy {
            it.subject.file to it.subject.firstLine
        }

        assertThat(counted.values.map { it.size }).contains(1, 2)
        assertThat(counted).allSatisfy { (file, line), branches ->
            assertThat(source.lineOrNull(file, line)?.note.orEmpty().split(", ")).hasSizeGreaterThanOrEqualTo(branches.size)
        }
    }

    @Test
    suspend fun `an unnoticed mutant marks its line, and one no case contains does not`() {
        val recorded = recorded("BurningCase")
        val (file, lines) = sources.entries.single()

        fun lineOf(text: String): Int {
            return lines.indexOfFirst {
                text in it
            } + 1
        }

        fun mutantOn(text: String): Mutant {
            return Mutant("$text/removed", MutantKind.Removed, text, text, null, file, lineOf(text), lineOf(text))
        }
        val contained = mutantOn("inline press()")
        val uncontained = mutantOn("inline fuse.blow()")
        val case = CaseMutation("BurningCase", "cases.semantifyr", setOf(contained.id), emptySet(), setOf(contained.id), emptySet())
        val mutation = MergedMutation(listOf(contained, uncontained), listOf(MutatedCase(recorded.suites.single(), case)), emptyList())
        val source = SourceCoverage(MergedCoverage(recorded.library, recorded.cases, mutation = mutation))

        assertThat(source.lineOrNull(file, lineOf("inline press()"))?.hasUnnoticedMutant).isTrue()
        assertThat(source.lineOrNull(file, lineOf("inline press()"))?.note).contains(UNNOTICED)
        assertThat(source.lineOrNull(file, lineOf("inline fuse.blow()"))?.hasUnnoticedMutant).isFalse()
    }

    @Test
    suspend fun `the page escapes what the files hold, and loads nothing`() {
        val merged = recorded("BurningCase")
        val case = merged.cases.single()
        val hostile = MergedCoverage(merged.library, listOf(case, RecordedCase("<img src=x>", case.coverage)))
        val hostileSources = sources.mapValues { (_, lines) ->
            lines.map {
                "$it </script><script>alert(1)</script><img src=y>"
            }
        }

        val page = coveragePage(hostile, hostileSources)

        assertThat(page).contains("&lt;img").doesNotContain("<script>alert", "<img src=x>", "<img src=y>")
        assertThat(Regex("""(src|href)="(?!data:|#)|url\((?!"data:)""").findAll(page).toList()).isEmpty()
    }

    @Test
    fun `the tokens of a line are its text`() {
        val lines = listOf("class Lamp { /* one", "two */ tran on() {", "", "    hours := 1 // \"three\"")

        assertThat(
            tokenLinesOf(lines).map { tokens ->
                tokens.joinToString("") {
                    it.text
                }
            },
        ).isEqualTo(lines)
    }
}
