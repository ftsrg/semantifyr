/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.ShapeAspect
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
                    SuiteFile(Path(suite), Path(suite), it)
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
        assertThat(line("// a line of comment", after = "tran idle()").state).isNull()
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
        assertThat(gap("Branches never taken")).containsExactly("`none`, in `Machine.init`", "`else`, in `Transition.fire`")
        assertThat(gap("Undecided")).containsExactly("`Timer.consume`", "`branch 2`, in `Timer.consume`")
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

        assertThat(guard).containsExactlyInAnyOrder("a written `guard`, never with `Signal` or `Timer` as `trigger`")
        assertThat(trigger).containsExactlyInAnyOrder(
            "`Signal` as `trigger`, never with a written `guard`",
            "`Timer` as `trigger`, never with a written `guard`",
        )
    }

    @Test
    fun `a shape seen from outside the instance is told in words, at what declares it`() {
        val state = machineElements.single { it.id == "State" }
        val target = machineElements.single { it.id == "Transition.to" }
        val source = machineElements.single { it.id == "Transition.from" }

        fun referrers(name: String, feature: LibraryElement): LibraryElement {
            return LibraryElement("${feature.id}/referrers=$name", ElementKind.Shape, name, feature.file, feature.firstLine, feature.lastLine, feature.id, CoverageTime.CompileTime, aspect = ShapeAspect.Referrers)
        }
        val shapes = listOf(referrers("none", target), referrers("several", target)) + listOf("Machine.states", "Machine.initial").map {
            LibraryElement("State/holder=$it", ElementKind.Shape, it, state.file, state.firstLine, state.lastLine, state.id, CoverageTime.CompileTime, aspect = ShapeAspect.Holder)
        }
        val seenTwice = referrers("one", source)
        val elements = machineElements.map { element ->
            if (element == state) {
                element.copy(shapes = (shapes + seenTwice).map { it.id })
            } else {
                element
            }
        } + shapes + seenTwice
        val file = unitCases.first()

        fun gaps(vararg seen: LibraryElement): Map<String, List<GapItem>> {
            val compiled = file.case.covered.getValue(CoverageTime.CompileTime) + seen.map { it.id }
            val case = file.case.copy(covered = file.case.covered + (CoverageTime.CompileTime to compiled))
            return reportOf(mapOf("unit" to listOf(CoverageFile(file.library.copy(elements = elements), case)))).gaps.associate {
                it.title to it.items
            }
        }

        assertThat(gaps().getValue("Shapes never seen").map { it.text }).contains(
            "the `to` of no or several `Transition`",
            "the holder `Machine.states` or `Machine.initial`, for a `State`",
        )
        val open = gaps(shapes[1], shapes[2]).values.flatten().single { it.text.startsWith("`State`, ") }
        assertThat(open.text).isEqualTo("`State`, 1 open")
        assertThat(open.details).containsExactly("the holder `Machine.states`, never with the `to` of several `Transition`")
        val openFromOutside = gaps(shapes[1], seenTwice).values.flatten().single { it.text.startsWith("`State`, ") }
        assertThat(openFromOutside.details).containsExactly("the `from` of one `Transition`, never with the `to` of several `Transition`")
    }

    @Test
    fun `an open combination is a missing test before it is an empty feature or an impossible pair`() {
        val everywhere = setOf("Transition.trigger=absent", "Transition.guard=written")
        val once = setOf("Transition.trigger=Timer", "Transition.guard=default")
        val cases = unitCases.mapIndexed { index, file ->
            val shapes = if (index == 0) {
                everywhere + once
            } else {
                everywhere
            }
            file.copy(case = file.case.copy(covered = mapOf(CoverageTime.CompileTime to shapes), combinations = emptySet()))
        }

        val combinations = reportOf(mapOf("unit" to cases)).gaps.filter {
            it.title.startsWith("Combinations")
        }.associate { group ->
            group.title to group.items.flatMap {
                it.details
            }
        }

        assertThat(combinations).containsExactlyEntriesOf(
            mapOf(
                "Combinations never seen" to listOf("a written `guard`, never with `Timer` as `trigger`"),
                "Combinations with nothing" to listOf("the default `guard`, never with no `trigger`, `Timer` as `trigger`"),
                "Combinations that may be impossible" to listOf("a written `guard`, never with no `trigger`"),
            ),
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
