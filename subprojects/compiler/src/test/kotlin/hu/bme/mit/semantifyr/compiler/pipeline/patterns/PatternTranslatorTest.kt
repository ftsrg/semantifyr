/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

@InjectWithOxsts
class PatternTranslatorTest {

    @Inject
    private lateinit var parseHelper: OxstsPackageParseHelper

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

    private fun translate(
        patterns: String,
        patternName: String,
    ): String {
        val parsed = parseHelper.parse(GRAPH + "\n" + patterns.trimIndent())
        parsed.assertNoResourceErrors()
        val pattern = parsed.oxstsPackage.declarations.filterIsInstance<PatternDeclaration>().single {
            it.name == patternName
        }
        return PatternTranslator(InstanceModelSymbols()).translate(pattern).dnf.toDefinitionString().trim()
    }

    companion object {
        private val GRAPH = """
            package test

            class Node {
                refers next: Node[0..*]
            }

            class Graph {
                contains nodes: Node[0..*]
            }
        """.trimIndent()
    }

}
