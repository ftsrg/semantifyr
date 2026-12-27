/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.ecore.EObject
import org.junit.jupiter.api.Test
import java.math.BigInteger

class PatternViolationReporterTest : PatternEvaluationTestBase() {

    private val librarySource = """
        package patterns::library

        class Node

        class Chain {
            contains head: Node

            derived refers tail: Node[1] {
                head(self, tail)
            }
        }

        global containment libraryNode: Node

        error pred node(node: Node) {
            Node(node)
        }

        error pred named(node: Node, count: int) "A node is refused" {
            Node(node)
            count == 1
        }

        warning pred lonely(node: Node) {
            Node(node)
        }

        warning pred spared(node: Node) "A node is spare" {
            Node(node)
        }
    """.trimIndent()

    private val modelSource = """
        package patterns::model

        import patterns::library

        global containment spare: Node

        class Case {
            contains chain: Chain
        }
    """.trimIndent()

    private val partsSource = """
        package patterns::model

        import patterns::library

        global containment part: Node
    """.trimIndent()

    @Test
    fun `an instance a library declaration creates is located on the nearest declaration of the case's package`() {
        val (library, model) = parsed()

        val location = locationOfMatch(library, model.classNamed("Case")) {
            listOf(instanceAt(it, "root.chain.head"))
        }

        assertThat(location).isSameAs(model.classNamed("Case").featureNamed("chain"))
    }

    @Test
    fun `an instance of a global declaration of the case's package is located on that declaration`() {
        val (library, model) = parsed()

        val location = locationOfMatch(library, model.classNamed("Case")) {
            listOf(instanceAt(it, "spare"))
        }

        assertThat(location).isSameAs(model.featureNamed("spare"))
    }

    @Test
    fun `an instance of a declaration in another file of the case's package is located on that declaration`() {
        val (library, model, parts) = parsed()

        val location = locationOfMatch(library, model.classNamed("Case")) {
            listOf(instanceAt(it, "part"))
        }

        assertThat(location).isSameAs(parts.featureNamed("part"))
    }

    @Test
    fun `an instance of a library's global declaration is located on the case's class`() {
        val (library, model) = parsed()

        val location = locationOfMatch(library, model.classNamed("Case")) {
            listOf(instanceAt(it, "libraryNode"))
        }

        assertThat(location).isSameAs(model.classNamed("Case"))
    }

    @Test
    fun `the case's instance is located on the case's class`() {
        val (library, model) = parsed()

        val location = locationOfMatch(library, model.classNamed("Case")) {
            listOf(instanceAt(it, "root"))
        }

        assertThat(location).isSameAs(model.classNamed("Case"))
    }

    @Test
    fun `a match is located by its first instance, and a match without one on the case's class`() {
        val (library, model) = parsed()

        val first = locationOfMatch(library, model.classNamed("Case")) {
            listOf(BigInteger.TWO, instanceAt(it, "spare"), instanceAt(it, "root.chain.head"))
        }
        val none = locationOfMatch(library, model.classNamed("Case")) {
            listOf(BigInteger.TWO)
        }

        assertThat(first).isSameAs(model.featureNamed("spare"))
        assertThat(none).isSameAs(model.classNamed("Case"))
    }

    @Test
    fun `an integer of a match beyond 32 bits is described by its digits`() {
        val (library, model) = parsed()

        val description = violationOf(model.classNamed("Case")) {
            PatternViolation.ErrorPredicate(library.patternNamed("node"), PatternMatch(listOf(BigInteger.TWO.pow(40))))
        }.description

        assertThat(description).isEqualTo("Error predicate 'node' matches (1099511627776)")
    }

    @Test
    fun `a match is described by the message of its predicate, or by its name without one, and by its arguments`() {
        val (library, model) = parsed()

        fun descriptionOf(violation: (Prepared) -> PatternViolation): String {
            return violationOf(model.classNamed("Case"), violation).description
        }

        assertThat(
            descriptionOf {
                PatternViolation.ErrorPredicate(library.patternNamed("named"), PatternMatch(listOf(instanceAt(it, "root.chain.head"), BigInteger.ONE)))
            },
        ).isEqualTo("A node is refused (root.chain.head, 1)")
        assertThat(
            descriptionOf {
                PatternViolation.WarningPredicate(library.patternNamed("lonely"), PatternMatch(listOf(instanceAt(it, "root.chain.head"))))
            },
        ).isEqualTo("Warning predicate 'lonely' matches (root.chain.head)")
        assertThat(
            descriptionOf {
                PatternViolation.WarningPredicate(library.patternNamed("spared"), PatternMatch(listOf(instanceAt(it, "root.chain.head"))))
            },
        ).isEqualTo("A node is spare (root.chain.head)")
    }

    @Test
    fun `a match of a warning predicate is located by its first instance`() {
        val (library, model) = parsed()

        val location = locationOf(model.classNamed("Case")) {
            PatternViolation.WarningPredicate(library.patternNamed("lonely"), PatternMatch(listOf(instanceAt(it, "root.chain.head"))))
        }

        assertThat(location).isSameAs(model.classNamed("Case").featureNamed("chain"))
    }

    @Test
    fun `a multiplicity violation is located on its holder`() {
        val (library, model) = parsed()
        val tail = library.classNamed("Chain").featureNamed("tail")

        val location = locationOf(model.classNamed("Case")) {
            PatternViolation.Multiplicity(tail, instanceAt(it, "root.chain"), 0, RangeEvaluation.ONE)
        }

        assertThat(location).isSameAs(model.classNamed("Case").featureNamed("chain"))
    }

    @Test
    fun `a case file without a package locates the instances of its own declarations only`() {
        val unpackaged = """
            import patterns::library

            global containment spare: Node

            class Case {
                contains chain: Chain
            }
        """.trimIndent()
        val stray = """
            import patterns::library

            global containment stray: Node
        """.trimIndent()
        val (library, model) = parse(
            mapOf(
                "library.semantifyr" to librarySource,
                "unpackaged.semantifyr" to unpackaged,
                "stray.semantifyr" to stray,
            ),
        )

        val own = locationOfMatch(library, model.classNamed("Case")) {
            listOf(instanceAt(it, "spare"))
        }
        val other = locationOfMatch(library, model.classNamed("Case")) {
            listOf(instanceAt(it, "stray"))
        }

        assertThat(own).isSameAs(model.featureNamed("spare"))
        assertThat(other).isSameAs(model.classNamed("Case"))
    }

    private fun parsed(): List<OxstsModelPackage> {
        return parse(
            mapOf(
                "library.semantifyr" to librarySource,
                "model.semantifyr" to modelSource,
                "parts.semantifyr" to partsSource,
            ),
        )
    }

    private fun locationOfMatch(
        library: OxstsModelPackage,
        caseClass: ClassDeclaration,
        arguments: (Prepared) -> List<Any>,
    ): EObject {
        return locationOf(caseClass) {
            PatternViolation.ErrorPredicate(library.patternNamed("node"), PatternMatch(arguments(it)))
        }
    }

    private fun locationOf(
        caseClass: ClassDeclaration,
        violation: (Prepared) -> PatternViolation,
    ): EObject {
        return violationOf(caseClass, violation).location
    }

    private fun violationOf(
        caseClass: ClassDeclaration,
        violation: (Prepared) -> PatternViolation,
    ): LocatedPatternViolation {
        return prepare(caseClass, OptimizationConfig.NONE) {
            it.compilationInjector.getInstance(PatternViolationReporter::class.java).diagnosticsOf(it.context.instanceTree, listOf(violation(it))).single()
        }
    }

}
