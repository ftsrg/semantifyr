/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import tools.refinery.logic.term.ConstantTerm
import tools.refinery.logic.valuation.Valuation
import java.math.BigInteger

class TermCompilerTest : PatternEvaluationTestBase() {

    private data class TermValue(
        val kind: PatternType.Kind,
        val value: Any?,
    )

    @Test
    fun `arithmetic on a real and an integer computes on reals`() {
        val values = valuesOf(
            "2.0 + 1",
            "2.0 - 0.5",
            "2.0 * 2",
            "1 / 4.0",
        )

        assertThat(values).containsExactly(
            TermValue(PatternType.Kind.REAL, 3.0),
            TermValue(PatternType.Kind.REAL, 1.5),
            TermValue(PatternType.Kind.REAL, 4.0),
            TermValue(PatternType.Kind.REAL, 0.25),
        )
    }

    @Test
    fun `a sign keeps the kind of its number`() {
        val values = valuesOf(
            "-2.0",
            "-2",
            "+2",
        )

        assertThat(values).containsExactly(
            TermValue(PatternType.Kind.REAL, -2.0),
            TermValue(PatternType.Kind.INT, BigInteger.valueOf(-2)),
            TermValue(PatternType.Kind.INT, BigInteger.TWO),
        )
    }

    @Test
    fun `an integer and a real are compared as reals`() {
        val holds = compiled("1", "1.0") { termCompiler, (left, right) ->
            termCompiler.comparisonOf(ComparisonOp.EQ, left, right).evaluate(Valuation.empty())
        }

        assertThat(holds).isTrue()
    }

    @Test
    fun `values that are no numbers are compared by equality`() {
        val termCompiler = TermCompiler(mock(), mock(), mock())
        val main = CompiledTerm(ConstantTerm(String::class.java, "main"), PatternType.Kind.STRING)
        val other = CompiledTerm(ConstantTerm(String::class.java, "other"), PatternType.Kind.STRING)

        val holds = listOf(
            termCompiler.comparisonOf(ComparisonOp.EQ, main, main),
            termCompiler.comparisonOf(ComparisonOp.EQ, main, other),
            termCompiler.comparisonOf(ComparisonOp.NOT_EQ, main, other),
        ).map {
            it.evaluate(Valuation.empty())
        }

        assertThat(holds).containsExactly(true, false, true)
    }

    @Test
    fun `a value assigned to a real is a real, and a negative zero is assigned as zero`() {
        val termCompiler = TermCompiler(mock(), mock(), mock())
        val two = CompiledTerm(ConstantTerm(BigInteger::class.java, BigInteger.TWO), PatternType.Kind.INT)
        val negativeZero = CompiledTerm(ConstantTerm(Double::class.javaObjectType, -0.0), PatternType.Kind.REAL)

        val values = listOf(two, negativeZero).map {
            val assigned = termCompiler.assignedTermOf(it, PatternType.Kind.REAL)
            TermValue(assigned.kind, assigned.untypedTerm().evaluate(Valuation.empty()))
        }

        assertThat(values).containsExactly(
            TermValue(PatternType.Kind.REAL, 2.0),
            TermValue(PatternType.Kind.REAL, 0.0),
        )
    }

    private fun valuesOf(vararg terms: String): List<TermValue> {
        return compiled(*terms) { _, compiledTerms ->
            compiledTerms.map {
                TermValue(it.kind, it.untypedTerm().evaluate(Valuation.empty()))
            }
        }
    }

    private fun <T> compiled(
        vararg terms: String,
        block: (TermCompiler, List<CompiledTerm>) -> T,
    ): T {
        // a pattern literal cannot start with a sign, so every term stands on the right of a comparison
        val comparisons = terms.joinToString("\n                ") {
            "0 == $it"
        }
        val model = """
            package patterns::terms

            pred terms() {
                $comparisons
            }

            class Case
        """.trimIndent()
        val parsed = parse(model, "terms.semantifyr")
        val clause = parsed.patternNamed("terms").bodies.single()
        return prepare(parsed.classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            val injector = prepared.compilationInjector
            val variant = injector.getInstance(PatternClauseAnalyzer::class.java).variantsOf(clause).single()
            val termCompiler = injector.getInstance(TermCompiler::class.java)
            val compiledTerms = clause.literals.map {
                termCompiler.compile((it as PatternComparison).right, ClauseScope(variant, mutableMapOf()), mutableListOf())
            }
            block(termCompiler, compiledTerms)
        }
    }

}
