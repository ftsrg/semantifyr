/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

private const val FILE = "Machine.semantifyr"

class ClassCoverageTest {

    private val source = """
        package machines

        abstract class Node { // class Node : Spring
            contains spring: Spring[0..1]
            contains lock: Spring[0..1]
        }
        class Start : Node
        @Label("class End : Start")
        class End
            : /* the last */ machines::Node,
            Marked
        {
            contains bell: Spring[0..1]
            tran ring() {
                rung := true
                rung := false
            }
        }
        abstract class Marked
        class Spring
        class Wire {
            refers target: Node
        }
    """.trimIndent().lines()

    private val nodeContents = content("Node", "spring", 4) + content("Node", "lock", 5)
    private val targetContents = listOf("none", "one").map {
        feature("Wire", "target", it, 20, FeatureRelation.ReferredBy)
    }
    private val bellContents = content("End", "bell", 13)

    private val library = libraryOf(
        listOf(LibraryFile(FILE, "1")),
        listOf(
            declaration("Node", 3, 6, notMeasured = "abstract"),
            declaration("Start", 7, 7, contents = nodeContents + targetContents),
            declaration("End", 8, 18, contents = nodeContents + bellContents + targetContents),
            declaration("Marked", 19, 19, notMeasured = "abstract"),
            declaration("Spring", 20, 20),
            declaration("Wire", 21, 23),
            LibraryElement("Node.spring", ElementKind.Feature, "spring", FILE, 4, 4, "machines::Node"),
            LibraryElement("Node.lock", ElementKind.Feature, "lock", FILE, 5, 5, "machines::Node"),
            LibraryElement("End.bell", ElementKind.Feature, "bell", FILE, 13, 13, "machines::End"),
            LibraryElement("Wire.target", ElementKind.Feature, "target", FILE, 22, 22, "machines::Wire"),
            LibraryElement("End.ring", ElementKind.Transition, "ring", FILE, 14, 17, "machines::End"),
            LibraryElement("End.ring:1", ElementKind.Operation, "rung := true", FILE, 15, 15, "End.ring"),
            LibraryElement("End.ring:2", ElementKind.Operation, "rung := false", FILE, 16, 16, "End.ring"),
        ) + nodeContents + targetContents + bellContents,
    )

    private fun declaration(
        name: String,
        firstLine: Int,
        lastLine: Int,
        contents: List<LibraryElement> = emptyList(),
        notMeasured: String? = null,
    ): LibraryElement {
        return LibraryElement(
            "machines::$name",
            ElementKind.Class,
            name,
            FILE,
            firstLine,
            lastLine,
            notMeasured = notMeasured,
            featureContents = contents.map {
                it.id
            },
        )
    }

    private fun content(
        owner: String,
        feature: String,
        line: Int,
    ): List<LibraryElement> {
        return listOf("nothing", "instance").map {
            feature(owner, feature, it, line, FeatureRelation.Holds)
        }
    }

    private fun feature(
        owner: String,
        feature: String,
        name: String,
        line: Int,
        relation: FeatureRelation,
    ): LibraryElement {
        return LibraryElement("$owner.$feature=$name", ElementKind.FeatureContent, name, FILE, line, line, "$owner.$feature", CoverageTime.CompileTime, relation = relation)
    }

    private fun case(
        suite: String,
        covered: Set<String>,
        unknown: Set<String> = emptySet(),
        featurePairs: Set<FeaturePair> = emptySet(),
    ): RecordedCase {
        return RecordedCase(
            suite,
            CaseCoverage(
                "Case",
                "model",
                mapOf(
                    CoverageTime.Static to covered,
                    CoverageTime.CompileTime to covered,
                    CoverageTime.VerificationTime to covered - unknown,
                ),
                unknown,
                featurePairs,
            ),
        )
    }

    private fun coverageOf(vararg cases: RecordedCase): Map<String, ClassCoverage> {
        return classCoveragesOf(MergedCoverage(library, cases.toList()), mapOf(FILE to source)).associateBy {
            it.declaration.name
        }
    }

    private fun <T> List<Uncovered<T>>.states(state: CoverageState, suite: Int = 0): Int {
        return count {
            it.stateInSuites[suite] == state
        }
    }

    @Test
    fun `a feature pair belongs to the most special class whose feature is in it`() {
        val seen = setOf("machines::End", "machines::Start", "Node.spring=nothing", "Node.lock=instance", "End.bell=nothing", "Wire.target=one")
        val coverage = coverageOf(case("unit", seen))

        fun pairsOf(name: String): List<List<String>> {
            val declared = coverage.getValue(name)
            return (declared.featurePairs + declared.improbablePairs).map {
                listOf(it.subject.first.id, it.subject.second.id)
            }
        }
        assertThat(pairsOf("Node")).containsExactlyInAnyOrder(
            listOf("Node.spring=nothing", "Node.lock=instance"),
            listOf("Node.spring=nothing", "Wire.target=one"),
            listOf("Node.lock=instance", "Wire.target=one"),
        )
        assertThat(pairsOf("End")).containsExactlyInAnyOrder(
            listOf("End.bell=nothing", "Node.spring=nothing"),
            listOf("End.bell=nothing", "Node.lock=instance"),
            listOf("End.bell=nothing", "Wire.target=one"),
        )
        assertThat(pairsOf("Start") + pairsOf("Wire")).isEmpty()
    }

    @Test
    fun `an instance of a class is one of every class above it, and an abstract class may have its own`() {
        val coverage = coverageOf(case("unit", setOf("machines::End")), case("unit", setOf("machines::Start")), case("unit", setOf("machines::Node")), case("unit", emptySet()))

        assertThat(
            coverage.mapValues {
                it.value.instances.covered
            },
        ).isEqualTo(mapOf("Node" to 3, "Start" to 1, "End" to 1, "Marked" to 1, "Spring" to 0, "Wire" to 0))
    }

    @Test
    fun `the operations, features, and feature pairs of a class are counted, the undecided ones apart`() {
        val end = coverageOf(
            case(
                "unit",
                setOf("machines::End", "Node.spring=nothing", "Node.lock=instance", "End.bell=nothing", "End.ring:1"),
                unknown = setOf("End.ring:1"),
                featurePairs = setOf(FeaturePair.of("Node.lock=instance", "End.bell=nothing")),
            ),
            case("unit", emptySet()),
            case("unit", emptySet()),
        ).getValue("End")

        assertThat(end.operations.states(CoverageState.Undecided)).isEqualTo(1)
        assertThat(end.operations.states(CoverageState.Uncovered)).isEqualTo(1)
        assertThat(end.featureContents.states(CoverageState.Uncovered)).isEqualTo(1)
        assertThat(end.featurePairs.states(CoverageState.Uncovered)).isEqualTo(1)
        assertThat(end.improbablePairs).isEmpty()
    }

    @Test
    fun `a case that stopped before compile-time leaves instances, features, and feature pairs undecided`() {
        val stopped = RecordedCase("unit", CaseCoverage("Stopped", "model", mapOf(CoverageTime.Static to setOf("machines::End"))))
        val end = coverageOf(case("unit", setOf("Node.spring=nothing", "End.bell=nothing")), stopped).getValue("End")

        assertThat(end.instances).isEqualTo(Count(0, 1, 2))
        assertThat(end.featureContents.map { it.state }).containsExactly(CoverageState.Undecided)
        assertThat(end.featurePairs.map { it.state }).containsExactly(CoverageState.Undecided)
    }

    @Test
    fun `what one suite covers is uncovered in the other alone`() {
        val coverage = coverageOf(case("unit", setOf("machines::End", "End.ring", "End.ring:1")), case("corpus", setOf("machines::End", "End.ring")))

        val (first, second) = coverage.getValue("End").operations

        assertThat(first.subject.id).isEqualTo("End.ring:1")
        assertThat(first.state).isEqualTo(CoverageState.Covered)
        assertThat(first.stateInSuites).containsExactly(CoverageState.Covered, CoverageState.Uncovered)
        assertThat(second.state).isEqualTo(CoverageState.Uncovered)
        assertThat(second.stateInSuites).containsExactly(CoverageState.Uncovered, CoverageState.Uncovered)
    }
}
