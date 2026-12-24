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

class MergedCoverageTest {

    private val library = libraryOf(
        listOf(
            LibraryFile("Machine.semantifyr", "1"),
        ),
        listOf(
            element("Trigger", ElementKind.Class, notMeasured = "abstract"),
            element("Machine", ElementKind.Class, shapes = listOf("trigger=absent", "trigger=Timer", "guard=default", "guard=written", "guard=never")),
            element("trigger", ElementKind.Feature, "Machine"),
            element("guard", ElementKind.Feature, "Machine"),
            shape("trigger=absent", "trigger"),
            shape("trigger=Timer", "trigger"),
            shape("guard=default", "guard"),
            shape("guard=written", "guard"),
            shape("guard=never", "guard"),
            element("start", ElementKind.Statement, "Machine"),
            element("stop", ElementKind.Statement, "Machine"),
            LibraryElement("stop:else", ElementKind.Branch, "else", "Machine.semantifyr", 1, 1, "stop", CoverageTime.VerificationTime),
        ),
    )

    private fun element(
        id: String,
        kind: ElementKind,
        owner: String? = null,
        notMeasured: String? = null,
        shapes: List<String> = emptyList(),
    ): LibraryElement {
        return LibraryElement(id, kind, id, "Machine.semantifyr", 1, 1, owner, notMeasured = notMeasured, shapes = shapes)
    }

    private fun shape(id: String, owner: String): LibraryElement {
        return LibraryElement(id, ElementKind.Shape, id.substringAfter("="), "Machine.semantifyr", 1, 1, owner, CoverageTime.CompileTime)
    }

    private fun suiteFile(
        suite: String,
        covered: Map<CoverageTime, Set<String>>,
        unknown: Set<String> = emptySet(),
        combinations: Set<Combination>? = null,
        library: Library = this.library,
    ): SuiteFile {
        return SuiteFile(suite, Path(suite, COVERAGE_FILE_NAME), CoverageFile(library, CaseCoverage("Case", "model", covered, unknown, combinations)))
    }

    @Test
    fun `files merge by union and keep their suites apart`() {
        val merged = MergedCoverage.merge(
            listOf(
                suiteFile("unit", mapOf(CoverageTime.Static to setOf("start"))),
                suiteFile("corpus", mapOf(CoverageTime.Static to setOf("start", "stop"))),
            ),
        )

        assertThat(statementsAt(merged, CoverageTime.Static)).isEqualTo(Total(ElementKind.Statement, CoverageTime.Static, 2, 0, 2))
        assertThat(statementsAt(merged.ofSuite("unit"), CoverageTime.Static)).isEqualTo(Total(ElementKind.Statement, CoverageTime.Static, 1, 0, 2))
        assertThat(
            merged.casesCovering("stop", CoverageTime.Static).map {
                it.suite
            },
        ).containsExactly("corpus")
    }

    private fun statementsAt(merged: MergedCoverage, time: CoverageTime): Total {
        return merged.totals().single {
            it.kind == ElementKind.Statement && it.time == time
        }
    }

    @Test
    fun `files of different libraries are refused naming both fingerprints`() {
        val changed = libraryOf(listOf(LibraryFile("Machine.semantifyr", "2")), library.elements)

        assertThatThrownBy {
            MergedCoverage.merge(
                listOf(
                    suiteFile("unit", emptyMap()),
                    suiteFile("corpus", emptyMap(), library = changed),
                ),
            )
        }.isInstanceOf(CoverageException::class.java).hasMessageContainingAll(library.fingerprint, changed.fingerprint)
    }

    @Test
    fun `an element undecided in one case and covered in another is covered`() {
        val undecided = suiteFile("unit", mapOf(CoverageTime.VerificationTime to emptySet()), unknown = setOf("start", "stop"))
        val covering = suiteFile("unit", mapOf(CoverageTime.VerificationTime to setOf("start")))

        val merged = MergedCoverage.merge(listOf(undecided, covering))

        assertThat(statementsAt(merged, CoverageTime.VerificationTime)).isEqualTo(Total(ElementKind.Statement, CoverageTime.VerificationTime, 1, 1, 2))
    }

    @Test
    fun `a total holds the measurable elements that its time counts, and only recorded times`() {
        val merged = MergedCoverage.merge(listOf(suiteFile("unit", mapOf(CoverageTime.Static to emptySet(), CoverageTime.CompileTime to setOf("Machine")))))

        assertThat(
            merged.totals().filter {
                it.kind == ElementKind.Class || it.kind == ElementKind.Shape || it.kind == ElementKind.Branch
            },
        ).containsExactly(
            Total(ElementKind.Class, CoverageTime.Static, 0, 0, 1),
            Total(ElementKind.Class, CoverageTime.CompileTime, 1, 0, 1),
            Total(ElementKind.Shape, CoverageTime.CompileTime, 0, 0, 5),
        )
    }

    @Test
    fun `an open combination pairs two features of one instance, each shape seen alone`() {
        val merged = MergedCoverage.merge(
            listOf(
                suiteFile(
                    "unit",
                    mapOf(CoverageTime.CompileTime to setOf("trigger=absent", "guard=written")),
                    combinations = setOf(Combination.of("trigger=absent", "guard=written")),
                ),
                suiteFile(
                    "unit",
                    mapOf(CoverageTime.CompileTime to setOf("trigger=Timer", "guard=default")),
                    combinations = setOf(Combination.of("trigger=Timer", "guard=default")),
                ),
            ),
        )

        assertThat(merged.openCombinations).containsExactlyInAnyOrder(
            Combination.of("trigger=absent", "guard=default"),
            Combination.of("trigger=Timer", "guard=written"),
        )
    }

    @Test
    fun `a later time may hold only what the time before it holds`() {
        val contained = suiteFile(
            "unit",
            mapOf(
                CoverageTime.Static to setOf("Machine", "start", "stop"),
                CoverageTime.CompileTime to setOf("Machine", "start", "guard=written"),
                CoverageTime.VerificationTime to setOf("start", "stop:else"),
            ),
        )
        val escaping = suiteFile(
            "unit",
            mapOf(
                CoverageTime.Static to setOf("start"),
                CoverageTime.CompileTime to setOf("Machine", "start"),
                CoverageTime.VerificationTime to setOf("start", "stop"),
            ),
        )

        assertThat(refinementViolations(contained.file)).isEmpty()
        assertThat(refinementViolations(escaping.file)).containsExactly(
            RefinementViolation("Machine", CoverageTime.CompileTime, CoverageTime.Static),
            RefinementViolation("stop", CoverageTime.VerificationTime, CoverageTime.CompileTime),
        )
    }
}
