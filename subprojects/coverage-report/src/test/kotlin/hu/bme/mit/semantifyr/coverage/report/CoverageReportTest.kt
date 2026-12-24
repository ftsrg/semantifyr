/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.RecordedCase
import hu.bme.mit.semantifyr.coverage.coverageResultOf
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

private const val LAMPS = "lamps::library"

class CoverageReportTest {

    @TempDir
    lateinit var directory: Path

    private suspend fun reportOf(vararg cases: String, upTo: CoverageTime = CoverageTime.VerificationTime): CoverageReport {
        val lamps = SmallLibrary(directory)
        val files = cases.map {
            val portfolio = verdictThenRounds(
                VerificationVerdict.Passed,
                ::witnessWithoutBranches,
                {
                    scriptedResult(VerificationVerdict.Failed)
                },
            )
            lamps.record(it, portfolio, CoverageConfiguration(upTo)).outcome.reportPath.resolveSibling("coverage.json")
        }
        val merged = MergedCoverage.merge(readSuites(listOf(files.first().parent.parent)))
        return CoverageReport(merged, readLibrarySource(lamps.folder, merged.library))
    }

    private fun CoverageReport.line(text: String): SourceLine {
        return files.single().lines.first {
            text in it.text
        }
    }

    private fun CoverageReport.gap(kind: GapKind): List<String> {
        return gaps.filter {
            it.kind == kind
        }.flatMap {
            it.items
        }.flatMap { item ->
            item.elements.map {
                it.id
            }
        }
    }

    @Test
    suspend fun `a line has the state its elements reach`() {
        val report = reportOf("BurningCase", "TwoLampsCase")

        assertThat(report.line("tran neverCalled").state).isEqualTo(ElementState.NotReachable)
        assertThat(report.line("hours := hours + 1").state).isEqualTo(ElementState.NotRun)
        assertThat(report.line("return true").state).isEqualTo(ElementState.Compiled)
        assertThat(report.line("inline press()").state).isEqualTo(ElementState.Run)
        assertThat(report.line("abstract class").state).isNull()
        assertThat(report.line("SPDX").state).isNull()
        assertThat(report.line("class Lamp").reachedBy?.cases).hasSize(2)
        assertThat(report.line("tran neverCalled").reachedBy).isNull()
    }

    @Test
    suspend fun `a gap is told once, at its outermost element`() {
        val report = reportOf("BurningCase", "MeteringCase")

        assertThat(report.gap(GapKind.Dead)).contains("$LAMPS::Lamp.neverCalled").doesNotContain("$LAMPS::Lamp.neverCalled:2")
        assertThat(report.gap(GapKind.UnusedClass)).containsExactlyInAnyOrder("$LAMPS::OpenContact", "$LAMPS::Chain")
        assertThat(report.gap(GapKind.NotCompiled)).containsExactly("$LAMPS::Lamp.main:3")
        assertThat(report.gap(GapKind.NotRun)).contains("$LAMPS::Meter.read:2", "$LAMPS::Meter.read:4", "$LAMPS::Fuse.blow").doesNotContain("$LAMPS::Meter.read:3", "$LAMPS::Fuse.blow:1")
    }

    @Test
    suspend fun `a branch and a feature content are open where what they belong to is reached`() {
        val report = reportOf("BurningCase")

        assertThat(report.gap(GapKind.Branch)).contains("$LAMPS::Lamp.main:1=else", "$LAMPS::Bulb.burn:1=branch 1").doesNotContain("$LAMPS::Meter.read:1=an element")
        assertThat(report.gap(GapKind.FeatureContent)).contains("$LAMPS::Lamp.contact=nothing", "$LAMPS::Sensor.fuse/referred-by=one").doesNotContain("$LAMPS::Chain.bulbs=none")
    }

    @Test
    suspend fun `an uncovered feature pair stands at the class of the instances that lack it`() {
        val report = reportOf("BurningCase", "UnpluggedCase", "MeteringCase")

        val lamp = report.gaps.single {
            it.kind == GapKind.EmptyFeaturePair
        }.items.single {
            it.at.id == "$LAMPS::Lamp"
        }

        assertThat(
            lamp.elements.map {
                it.id
            },
        ).containsExactlyInAnyOrder("$LAMPS::Lamp.contact=nothing", "$LAMPS::Lamp.contact=ClosedContact", "$LAMPS::Lamp.bulbs=none", "$LAMPS::Lamp.bulbs=several")
    }

    @Test
    suspend fun `what stopped at an earlier time is undecided`() {
        val report = reportOf("BurningCase", upTo = CoverageTime.Static)
        val merged = MergedCoverage(report.merged.library, report.merged.cases + reportOf("MeteringCase").merged.cases)

        assertThat(CoverageReport(merged, emptySources(merged)).gap(GapKind.Undecided)).contains("$LAMPS::Lamp").doesNotContain("$LAMPS::Lamp.neverCalled")
    }

    private fun emptySources(merged: MergedCoverage): Map<String, List<String>> {
        return merged.library.files.associate {
            it.path to emptyList()
        }
    }

    @Test
    suspend fun `the page escapes what the files hold, and loads nothing`() {
        val report = reportOf("BurningCase")
        val case = report.merged.cases.single()
        val hostile = MergedCoverage(report.merged.library, listOf(RecordedCase("<img src=x>", case.coverage.copy(name = "</script><script>alert(1)</script>"))))
        val sources = hostile.library.files.associate {
            it.path to listOf("<img src=y>")
        }

        val page = coveragePage(CoverageReport(hostile, sources), coverageResultOf(hostile))

        assertThat(page).contains("&lt;img src=y").doesNotContain("<script>alert", "<img src=x>", "<img src=y>")
        assertThat(Regex("""(src|href)="(?!data:|#)|url\((?!"data:)""").findAll(page).toList()).isEmpty()
    }
}
