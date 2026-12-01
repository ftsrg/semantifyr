/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternValueTypes
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

@InjectWithOxsts
class PatternTranslatorTest {

    @Inject
    private lateinit var parseHelper: OxstsPackageParseHelper

    @Inject
    private lateinit var patternValueTypes: PatternValueTypes

    @Test
    fun `a typed parameter is a type literal of every clause`() {
        val translated = translate(
            """
            pred linked(Node first, second) <->
                next(first, second)
            ;
                next(second, first).
            """,
            "linked",
        )

        assertThat(translated).isEqualTo(
            """
            pred linked(first, second) <->
                @RelationView("key") Node(first),
                @RelationView("key") next(first, second)
            ;
                @RelationView("key") Node(first),
                @RelationView("key") next(second, first).
            """.trimIndent(),
        )
    }

    @Test
    fun `a negated transitive closure calls a closure query of its own`() {
        val translated = translate(
            """
            pred unreachable(Node source, Node target) <->
                !next+(source, target).
            """,
            "unreachable",
        )

        assertThat(translated).isEqualTo(
            """
            pred unreachable(source, target) <->
                @RelationView("key") Node(source),
                @RelationView("key") Node(target),
                !(@Dnf next#key+(source, target)).
            """.trimIndent(),
        )
    }

    @Test
    fun `every underscore is a variable of its own and equalities compare nodes`() {
        val translated = translate(
            """
            pred branching(Node node) <->
                next(node, first),
                next(node, second),
                first != second,
                Graph(_),
                Graph(_).
            """,
            "branching",
        )

        assertThat(translated).isEqualTo(
            """
            pred branching(node) <->
                @RelationView("key") Node(node),
                @RelationView("key") next(node, first),
                @RelationView("key") next(node, second),
                first !== second,
                @RelationView("key") Graph(_),
                @RelationView("key") Graph(_).
            """.trimIndent(),
        )
    }

    @Test
    fun `a count is a check of the count of the counted call`() {
        val translated = translate(
            """
            pred hub(Graph graph) <->
                count { nodes(graph, _) } >= 3.
            """,
            "hub",
        )

        assertThat(translated).isEqualTo(
            """
            pred hub(graph) <->
                @RelationView("key") Graph(graph),
                ((count @RelationView("key") nodes(graph, _) >= 3)).
            """.trimIndent(),
        )
    }

    @Test
    fun `a pattern call calls the called pattern's query`() {
        val translated = translate(
            """
            pred edge(Node source, Node target) <->
                next(source, target).

            pred loop(Node node) <->
                edge+(node, node).
            """,
            "loop",
        )

        assertThat(translated).isEqualTo(
            """
            pred loop(node) <->
                @RelationView("key") Node(node),
                @Dnf edge+(node, node).
            """.trimIndent(),
        )
    }

    @Test
    fun `a data feature read in a term is a call of its function with the value as output`() {
        val translated = translate(
            """
            pred heavy(Node node) <->
                weight(node) * 2 > 3.
            """,
            "heavy",
        )

        assertThat(translated).isEqualTo(
            """
            pred heavy(node) <->
                @RelationView("key") Node(node),
                @RelationView("function") weight(node, weight),
                (((weight * 2) > 3)).
            """.trimIndent(),
        )
    }

    @Test
    fun `a bool data feature called as a literal holds where its value is true`() {
        val translated = translate(
            """
            pred live(Node node) <->
                active(node).
            """,
            "live",
        )

        assertThat(translated).isEqualTo(
            """
            pred live(node) <->
                @RelationView("key") Node(node),
                @RelationView("true") active(node).
            """.trimIndent(),
        )
    }

    @Test
    fun `a value aggregation aggregates a functional query over the aggregated call's variables`() {
        val translated = translate(
            """
            pred heaviest(Graph graph, Node node) <->
                nodes(graph, node),
                weight(node) == max { nodes(graph, other) -> weight(other) }.
            """,
            "heaviest",
        )

        assertThat(translated).isEqualTo(
            """
            pred heaviest(graph, node) <->
                @RelationView("key") Graph(graph),
                @RelationView("key") Node(node),
                @RelationView("key") nodes(graph, node),
                @RelationView("function") weight(node, weight),
                ((weight == @Dnf nodes#MAX(graph, other, @Aggregate("tools.refinery.logic.term.ExtremeValueAggregator") value))).
            """.trimIndent(),
        )
    }

    private fun translate(
        patterns: String,
        patternName: String,
    ): String {
        val parsed = parseHelper.parse(GRAPH + "\n" + patterns.trimIndent())
        parsed.assertNoResourceErrors()
        val pattern = parsed.oxstsPackage.declarations.filterIsInstance<PatternDeclaration>().single {
            it.name == patternName
        }
        val definition = PatternTranslator(InstanceModelSymbols(patternValueTypes)).translate(pattern).dnf.toDefinitionString().trim()
        // an aggregator prints its identity and an aggregated value its generated name
        return definition.replace(Regex("Aggregator@[0-9a-f]+"), "Aggregator").replace(Regex("_[0-9a-f]{8}(_[0-9a-f]{4}){3}_[0-9a-f]{12}"), "value")
    }

    companion object {
        private val GRAPH = """
            package test

            class Node {
                refers next: Node[0..*]
                refers weight: int = 0
                refers active: bool = true
            }

            class Graph {
                contains nodes: Node[0..*]
            }
        """.trimIndent()
    }

}
