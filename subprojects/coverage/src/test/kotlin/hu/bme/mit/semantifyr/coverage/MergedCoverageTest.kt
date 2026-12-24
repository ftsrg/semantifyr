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
            element("Machine", ElementKind.Class, featureContents = listOf("trigger=nothing", "trigger=Timer", "guard=not redefined", "guard=redefined", "guard=never")),
            element("trigger", ElementKind.Feature, "Machine"),
            element("guard", ElementKind.Feature, "Machine"),
            content("trigger=nothing", "trigger"),
            content("trigger=Timer", "trigger"),
            content("guard=not redefined", "guard"),
            content("guard=redefined", "guard"),
            content("guard=never", "guard"),
            element("start", ElementKind.Operation, "Machine"),
            element("stop", ElementKind.Operation, "Machine"),
            LibraryElement("stop:else", ElementKind.Branch, "else", "Machine.semantifyr", 1, 1, "stop", CoverageTime.VerificationTime),
        ),
    )

    private fun element(
        id: String,
        kind: ElementKind,
        owner: String? = null,
        notMeasured: String? = null,
        featureContents: List<String> = emptyList(),
    ): LibraryElement {
        return LibraryElement(id, kind, id, "Machine.semantifyr", 1, 1, owner, notMeasured = notMeasured, featureContents = featureContents)
    }

    private fun content(id: String, owner: String): LibraryElement {
        return LibraryElement(id, ElementKind.FeatureContent, id.substringAfter("="), "Machine.semantifyr", 1, 1, owner, CoverageTime.CompileTime)
    }

    private fun suiteFile(
        suite: String,
        covered: Map<CoverageTime, Set<String>>,
        unknown: Set<String> = emptySet(),
        featurePairs: Set<FeaturePair>? = null,
        library: Library = this.library,
        steps: StepCoverage? = null,
    ): SuiteFile<CoverageFile> {
        return SuiteFile(Path(suite), Path(suite, COVERAGE_FILE_NAME), CoverageFile(library, CaseCoverage("Case", "model", covered, unknown, featurePairs, steps)))
    }

    @Test
    fun `files merge by union and keep their suites apart`() {
        val merged = MergedCoverage.merge(
            listOf(
                suiteFile("unit", mapOf(CoverageTime.Static to setOf("start"))),
                suiteFile("corpus", mapOf(CoverageTime.Static to setOf("start", "stop"))),
            ),
        )

        assertThat(operationsAt(merged, CoverageTime.Static)).isEqualTo(Total(ElementKind.Operation, CoverageTime.Static, Count(2, 0, 2)))
        assertThat(operationsAt(merged.ofSuite("unit"), CoverageTime.Static)).isEqualTo(Total(ElementKind.Operation, CoverageTime.Static, Count(1, 0, 2)))
        assertThat(
            merged.casesCovering("stop", CoverageTime.Static).map {
                it.suite
            },
        ).containsExactly("corpus")
    }

    private fun operationsAt(merged: MergedCoverage, time: CoverageTime): Total {
        return merged.totals().single {
            it.kind == ElementKind.Operation && it.time == time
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

        assertThat(operationsAt(merged, CoverageTime.VerificationTime)).isEqualTo(Total(ElementKind.Operation, CoverageTime.VerificationTime, Count(1, 1, 2)))
    }

    @Test
    fun `what a case covers at the last time it recorded is undecided at the next`() {
        val merged = MergedCoverage.merge(
            listOf(
                suiteFile("unit", mapOf(CoverageTime.Static to setOf("Machine", "start", "stop"))),
                suiteFile("unit", mapOf(CoverageTime.Static to setOf("start"), CoverageTime.CompileTime to setOf("start"))),
                suiteFile("unit", CoverageTime.entries.associateWith { emptySet() }),
            ),
        )

        assertThat(stateOf(merged, "Machine")).isEqualTo(ElementState.Undecided)
        assertThat(stateOf(merged, "start")).isEqualTo(ElementState.Undecided)
        assertThat(operationsAt(merged, CoverageTime.CompileTime)).isEqualTo(Total(ElementKind.Operation, CoverageTime.CompileTime, Count(1, 1, 2)))
        assertThat(operationsAt(merged, CoverageTime.VerificationTime)).isEqualTo(Total(ElementKind.Operation, CoverageTime.VerificationTime, Count(0, 2, 2)))
        assertThat(stateOf(merged, "stop:else")).isEqualTo(ElementState.Undecided)
        assertThat(stateOf(merged, "trigger=nothing")).isEqualTo(ElementState.Undecided)
        assertThat(coverageResultOf(merged).gaps.map { it.state }).contains(ElementState.Undecided)
    }

    private fun stateOf(merged: MergedCoverage, id: String): ElementState? {
        return merged.stateOf(
            library.elements.single {
                it.id == id
            },
        )
    }

    @Test
    fun `an undecided step is neither open nor out of the total`() {
        val restart = Step("stop", "start")
        val repeat = Step("start", "start")
        val merged = MergedCoverage.merge(
            listOf(
                suiteFile("unit", emptyMap(), steps = StepCoverage(setOf(restart, repeat), emptySet(), setOf(restart))),
            ),
        )

        val result = coverageResultOf(merged)

        assertThat(result.uncoveredSteps).containsExactly(repeat)
        assertThat(result.undecidedSteps).containsExactly(restart)
        assertThat(result.steps).isEqualTo(Count(0, 1, 2))
    }

    @Test
    fun `files that list other elements for one fingerprint are refused`() {
        val other = library.copy(elements = library.elements.drop(1))

        assertThatThrownBy {
            MergedCoverage.merge(listOf(suiteFile("unit", emptyMap()), suiteFile("corpus", emptyMap(), library = other)))
        }.isInstanceOf(CoverageException::class.java)
    }

    @Test
    fun `a total holds the measurable elements that its time counts, and only recorded times`() {
        val merged = MergedCoverage.merge(listOf(suiteFile("unit", mapOf(CoverageTime.Static to emptySet(), CoverageTime.CompileTime to setOf("Machine")))))

        assertThat(
            merged.totals().filter {
                it.kind == ElementKind.Class || it.kind == ElementKind.FeatureContent || it.kind == ElementKind.Branch
            },
        ).containsExactly(
            Total(ElementKind.Class, CoverageTime.Static, Count(0, 0, 1)),
            Total(ElementKind.Class, CoverageTime.CompileTime, Count(1, 0, 1)),
            Total(ElementKind.FeatureContent, CoverageTime.CompileTime, Count(0, 0, 5)),
        )
    }

    @Test
    fun `an uncovered feature pair joins two features of one instance, each content seen alone`() {
        val merged = MergedCoverage.merge(
            listOf(
                suiteFile(
                    "unit",
                    mapOf(CoverageTime.CompileTime to setOf("trigger=nothing", "guard=redefined")),
                    featurePairs = setOf(FeaturePair.of("trigger=nothing", "guard=redefined")),
                ),
                suiteFile(
                    "unit",
                    mapOf(CoverageTime.CompileTime to setOf("trigger=Timer", "guard=not redefined")),
                    featurePairs = setOf(FeaturePair.of("trigger=Timer", "guard=not redefined")),
                ),
            ),
        )

        assertThat(merged.uncoveredFeaturePairs).containsExactlyInAnyOrder(
            UncoveredFeaturePair("guard=not redefined", "trigger=nothing", FeaturePairKind.Empty),
            UncoveredFeaturePair("guard=redefined", "trigger=Timer", FeaturePairKind.Present),
        )
    }

    @Test
    fun `a feature pair of what most cases have, and never together, may be impossible`() {
        val contents = setOf("trigger=Timer", "guard=redefined")
        val everywhere = suiteFile("unit", mapOf(CoverageTime.CompileTime to contents), featurePairs = emptySet())
        val elsewhere = suiteFile("unit", mapOf(CoverageTime.CompileTime to emptySet()))

        assertThat(MergedCoverage.merge(listOf(everywhere, everywhere, elsewhere)).uncoveredFeaturePairs.single().kind).isEqualTo(FeaturePairKind.Common)
        assertThat(MergedCoverage.merge(listOf(everywhere, elsewhere)).uncoveredFeaturePairs.single().kind).isEqualTo(FeaturePairKind.Present)
    }

    @Test
    fun `a feature pair that a case with an instance of the class leaves open is undecided`() {
        val seen = suiteFile("unit", mapOf(CoverageTime.CompileTime to setOf("trigger=Timer", "guard=redefined")), featurePairs = emptySet())
        val stopped = suiteFile("unit", mapOf(CoverageTime.Static to setOf("Machine")))

        val result = coverageResultOf(MergedCoverage.merge(listOf(seen, stopped)))

        assertThat(result.undecidedFeaturePairs).containsExactly(FeaturePair.of("trigger=Timer", "guard=redefined"))
        assertThat(result.uncoveredFeaturePairs).isEmpty()
        assertThat(result.featurePairs).isEqualTo(Count(0, 1, 1))
    }

    @Test
    fun `the result names the cases that cover an element at the last time it is covered`() {
        val compiled = suiteFile("unit", mapOf(CoverageTime.Static to setOf("start"), CoverageTime.CompileTime to setOf("start")), featurePairs = emptySet())
        val reachable = suiteFile("corpus", mapOf(CoverageTime.Static to setOf("start")))

        val start = coverageResultOf(MergedCoverage.merge(listOf(reachable, compiled))).elementCases.single()

        assertThat(start.element).isEqualTo("start")
        assertThat(start.time).isEqualTo(CoverageTime.CompileTime)
        assertThat(start.cases).containsExactly(1)
    }

    @Test
    fun `each suite is counted against the feature pairs uncovered by all`() {
        val unit = suiteFile("unit", mapOf(CoverageTime.CompileTime to setOf("trigger=nothing", "guard=redefined")), featurePairs = setOf(FeaturePair.of("trigger=nothing", "guard=redefined")))
        val corpus = suiteFile("corpus", mapOf(CoverageTime.CompileTime to setOf("trigger=Timer", "guard=redefined")), featurePairs = emptySet())

        val result = coverageResultOf(MergedCoverage.merge(listOf(unit, corpus)))

        assertThat(result.featurePairs).isEqualTo(Count(1, 0, 2))
        assertThat(
            result.suites.map {
                it.featurePairs
            },
        ).containsExactly(Count(1, 0, 2), Count(0, 0, 2))
    }

    @Test
    fun `a later time may hold only what the time before it holds`() {
        val contained = suiteFile(
            "unit",
            mapOf(
                CoverageTime.Static to setOf("Machine", "start", "stop"),
                CoverageTime.CompileTime to setOf("Machine", "start", "guard=redefined"),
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
