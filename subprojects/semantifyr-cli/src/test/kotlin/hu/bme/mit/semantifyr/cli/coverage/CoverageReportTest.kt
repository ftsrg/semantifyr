/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.coverage

import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.SuiteFile
import hu.bme.mit.semantifyr.coverage.coverageResultOf
import hu.bme.mit.semantifyr.coverage.readLibrarySource
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class CoverageReportTest {

    private val report = reportOf(mapOf("unit" to unitCases, "corpus" to corpusCases))

    private fun reportOf(suites: Map<String, List<CoverageFile>>): CoverageReport {
        val merged = MergedCoverage.merge(
            suites.flatMap { (suite, files) ->
                files.map {
                    SuiteFile(suite, Path(suite), it)
                }
            },
        )
        return CoverageReport(merged, readLibrarySource(machineLibrary, merged.library))
    }

    private fun line(text: String, after: String): SourceLine {
        return report.files.flatMap {
            it.lines
        }.dropWhile {
            after !in it.text
        }.first {
            text in it.text
        }
    }

    private fun gap(title: String): List<String> {
        return report.gaps.single {
            it.title == title
        }.items.map {
            it.text
        }
    }

    @Test
    fun `a line has the state its elements reach`() {
        assertThat(line("active := nothing", after = "tran complete()").state).isEqualTo(ElementState.NotReachable)
        assertThat(line("count := 0", after = "class Counter").state).isEqualTo(ElementState.NotCompiled)
        assertThat(line("waited >= delay + 10", after = "class Timer").state).isEqualTo(ElementState.NotRun)
        assertThat(line("waited := 0", after = "delay + 10").state).isEqualTo(ElementState.Undecided)
        assertThat(line("return true", after = "class Guard").state).isEqualTo(ElementState.Compiled)
        assertThat(line("isEnabled()", after = "tran fire()").state).isEqualTo(ElementState.Run)
    }

    @Test
    fun `a line without a measured element has no state`() {
        assertThat(line("abstract tran start", after = "abstract class").state).isNull()
        assertThat(line("// left behind", after = "tran idle()").state).isNull()
        assertThat(line("import", after = "package").state).isNull()
    }

    @Test
    fun `a line names the cases of the latest time it reaches`() {
        val reachedBy = line("waited >= delay)", after = "class Timer").reachedBy

        assertThat(reachedBy?.verb).isEqualTo("Run")
        assertThat(
            reachedBy?.cases?.map {
                "${it.suite} ${it.coverage.name.substringAfterLast("::")}"
            },
        ).containsExactly("unit TimerFiresAfterItsDelay", "corpus CrossingClosesInTime")
    }

    @Test
    fun `a gap is told once, at its outermost element`() {
        assertThat(gap("Dead code")).containsExactly("`Machine.complete`, with 2 statements")
        assertThat(gap("Classes no test uses")).containsExactly("`ClosedGuard`")
        assertThat(gap("Never compiled")).containsExactly("`Counter`, with 2 statements")
        assertThat(gap("Never run")).containsExactly("`Timer.consume`")
    }

    @Test
    fun `an inner gap of another kind is told apart from the outer one`() {
        val case = unitCases.first().case
        val outerNotRun = case.covered + mapOf(
            CoverageTime.CompileTime to case.covered.getValue(CoverageTime.CompileTime) - "Transition.fire:4",
            CoverageTime.VerificationTime to case.covered.getValue(CoverageTime.VerificationTime) - setOf("Transition.fire:3", "Transition.fire:4"),
        )
        val file = unitCases.first().copy(case = case.copy(covered = outerNotRun))

        val gaps = reportOf(mapOf("unit" to listOf(file))).gaps.associate { group ->
            group.title to group.items.map {
                it.source
            }
        }

        assertThat(gaps.getValue("Never run")).contains("if (from != to)")
        assertThat(gaps.getValue("Never compiled")).contains("machine.active := to")
    }

    @Test
    fun `a branch is open only where its statement is reached`() {
        assertThat(gap("Branches never taken")).containsExactly("`none`", "`else`")
        assertThat(gap("Undecided")).containsExactly("`Timer.consume`", "`branch 2`")
        assertThat(
            line("if (from != to)", after = "tran fire()").notes.map {
                it.summary
            },
        ).containsExactly("`else` never taken")
    }

    @Test
    fun `a feature tells its open combinations in words, for both features`() {
        val guard = line("contains guard", after = "class Transition").notes.flatMap {
            it.details
        }
        val trigger = line("contains trigger", after = "class Transition").notes.flatMap {
            it.details
        }

        assertThat(guard).containsExactlyInAnyOrder("a written `guard`, never together with `Signal` or `Timer` as `trigger`")
        assertThat(trigger).containsExactlyInAnyOrder(
            "`Signal` as `trigger`, never together with a written `guard`",
            "`Timer` as `trigger`, never together with a written `guard`",
        )
    }

    @Test
    fun `suites stand side by side against the same combinations`() {
        val result = coverageResultOf(report.merged)

        assertThat(
            result.suites.map {
                it.name
            },
        ).containsExactly("unit", "corpus")
        assertThat(
            result.suites.mapNotNull {
                it.combinations?.total
            }.distinct(),
        ).containsExactly(result.combinations?.total)
    }

    @Test
    fun `text from the library and the files is escaped in the page`() {
        val file = unitCases.first()
        val hostile = file.copy(case = file.case.copy(name = "</script><script>alert(1)</script>"))
        val hostileReport = reportOf(mapOf("<img src=x>" to listOf(hostile)))

        val page = coveragePage(hostileReport, coverageResultOf(hostileReport.merged))

        assertThat(page).doesNotContain("<script>alert", "<img src=x>").contains("inline for (transition in transitions)")
    }

    @Test
    fun `the page loads nothing`() {
        val page = coveragePage(report, coverageResultOf(report.merged))

        assertThat(Regex("""(src|href)="(?!data:|#)|url\((?!"data:)""").findAll(page).toList()).isEmpty()
    }
}
