/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ClassCoverageTest {

    private val nodeContents = content("Node", "spring") + content("Node", "lock")
    private val targetContents = listOf("none", "one").map {
        feature("Wire", "target", it, FeatureRelation.ReferredBy)
    }
    private val bellContents = content("End", "bell")

    private val library = libraryOf(
        listOf(LibraryFile("Machine.semantifyr", "1")),
        listOf(
            declaration("Node", notMeasured = "abstract"),
            declaration("Start", listOf("machines::Node"), contents = nodeContents + targetContents),
            declaration("End", listOf("machines::Node", "machines::Marked"), contents = nodeContents + bellContents + targetContents),
            declaration("Marked", notMeasured = "abstract"),
            declaration("Spring"),
            declaration("Wire"),
            element("Node.spring", ElementKind.Feature, "spring", "machines::Node"),
            element("Node.lock", ElementKind.Feature, "lock", "machines::Node"),
            element("End.bell", ElementKind.Feature, "bell", "machines::End"),
            element("Wire.target", ElementKind.Feature, "target", "machines::Wire"),
            element("End.ring", ElementKind.Transition, "ring", "machines::End"),
            element("End.ring:1", ElementKind.Operation, "rung := true", "End.ring"),
            element("End.ring:2", ElementKind.Operation, "rung := false", "End.ring"),
            branch("End.ring:1", "then"),
            branch("End.ring:1", "else"),
            branch("End.ring:2", "then"),
        ) + nodeContents + targetContents + bellContents,
    )

    private fun declaration(
        name: String,
        superclasses: List<String> = emptyList(),
        contents: List<LibraryElement> = emptyList(),
        notMeasured: String? = null,
    ): LibraryElement {
        return LibraryElement(
            "machines::$name",
            ElementKind.Class,
            name,
            "Machine.semantifyr",
            1,
            1,
            notMeasured = notMeasured,
            superclasses = superclasses,
            featureContents = contents.map {
                it.id
            },
        )
    }

    private fun element(
        id: String,
        kind: ElementKind,
        name: String,
        owner: String,
    ): LibraryElement {
        return LibraryElement(id, kind, name, "Machine.semantifyr", 1, 1, owner)
    }

    private fun branch(operation: String, name: String): LibraryElement {
        return LibraryElement("$operation=$name", ElementKind.Branch, name, "Machine.semantifyr", 1, 1, operation, CoverageTime.VerificationTime)
    }

    private fun content(
        owner: String,
        feature: String,
    ): List<LibraryElement> {
        return listOf("nothing", "instance").map {
            feature(owner, feature, it, FeatureRelation.Holds)
        }
    }

    private fun feature(
        owner: String,
        feature: String,
        name: String,
        relation: FeatureRelation,
    ): LibraryElement {
        return LibraryElement("$owner.$feature=$name", ElementKind.FeatureContent, name, "Machine.semantifyr", 1, 1, "$owner.$feature", CoverageTime.CompileTime, relation = relation)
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
        return classCoveragesOf(MergedCoverage(library, cases.toList())).associateBy {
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
    fun `a branch is counted where its operation is covered, and undecided ones apart`() {
        val operations = setOf("machines::End", "End.ring", "End.ring:1")
        val unit = case("unit", operations + "End.ring:1=then", unknown = setOf("End.ring:1=else"))
        val corpus = case("corpus", operations)
        val without = case("without", setOf("machines::End"))

        val branches = coverageOf(unit, corpus, without).getValue("End").branches

        assertThat(
            branches.associate {
                it.subject.id to it.stateInSuites
            },
        ).isEqualTo(
            mapOf(
                "End.ring:1=then" to listOf(CoverageState.Covered, CoverageState.Uncovered, CoverageState.Covered),
                "End.ring:1=else" to listOf(CoverageState.Undecided, CoverageState.Uncovered, CoverageState.Covered),
            ),
        )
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

    @Test
    fun `an unnoticed mutant belongs to the class of its operation, in each suite`() {
        val mutant = Mutant("End.ring:1/removed", MutantKind.Removed, "End.ring:1", "rung := true", null, "Machine.semantifyr", 1, 1)
        val cases = listOf(
            MutatedCase("unit", CaseMutation("Case", "model", setOf(mutant.id), emptySet(), setOf(mutant.id), emptySet())),
            MutatedCase("corpus", CaseMutation("Case", "model", setOf(mutant.id), setOf(mutant.id), emptySet(), emptySet())),
        )
        val merged = MergedCoverage(library, listOf(case("unit", emptySet()), case("corpus", emptySet())), mutation = MergedMutation(listOf(mutant), cases, emptyList()))

        val byClass = classCoveragesOf(merged).associate {
            it.declaration.name to it.mutants
        }

        val unnoticed = checkNotNull(byClass["End"]).single()
        assertThat(unnoticed.state).isEqualTo(CoverageState.Covered)
        assertThat(unnoticed.stateInSuites).containsExactly(CoverageState.Uncovered, CoverageState.Covered)
        assertThat(byClass["Node"]).isEmpty()
    }
}
