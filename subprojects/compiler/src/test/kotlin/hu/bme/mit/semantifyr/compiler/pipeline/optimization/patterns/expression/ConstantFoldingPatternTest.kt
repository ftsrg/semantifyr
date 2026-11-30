/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.optimization.patterns.expression

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.expression.ConstantExpressionEvaluationTransformer
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.patterns.PatternTestBase
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider
import org.junit.jupiter.api.Test

class ConstantFoldingPatternTest : PatternTestBase() {
    @Inject
    private lateinit var evaluatorProvider: ConstantExpressionEvaluatorProvider

    private fun pattern(): ConstantFoldingPattern {
        return ConstantFoldingPattern(evaluatorProvider, ConstantExpressionEvaluationTransformer())
    }

    @Test
    fun `pure operator expression over literals folds to a literal`() = assertPatternTransforms(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            init {
            }
            tran {
            }
            prop {
                AG (1 + 2 == 3)
            }
        """,
        expected = """
            inlined oxsts of semantifyr::Anything
            init {
            }
            tran {
            }
            prop {
                AG true
            }
        """,
    )

    @Test
    fun `expression with non-constant operand is not folded`() = assertPatternDoesNotMatch(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            var value: int := 0
            init {
            }
            tran {
            }
            prop {
                AG (value + 1 == 0)
            }
        """,
    )

    @Test
    fun `comparison with a negative literal operand folds to a literal`() = assertPatternTransforms(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            init {
            }
            tran {
                assume(- 1 == 3)
            }
            prop {
                AG true
            }
        """,
        expected = """
            inlined oxsts of semantifyr::Anything
            init {
            }
            tran {
                assume false
            }
            prop {
                AG true
            }
        """,
    )

    @Test
    fun `arithmetic over negative literals folds to a literal`() = assertPatternTransforms(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            init {
            }
            tran {
            }
            prop {
                AG (- 1 + 2 == 1)
            }
        """,
        expected = """
            inlined oxsts of semantifyr::Anything
            init {
            }
            tran {
            }
            prop {
                AG true
            }
        """,
    )

    @Test
    fun `negative literal alone does not re-collapse into itself`() = assertPatternDoesNotMatch(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            var value: int := - 1
            init {
            }
            tran {
            }
            prop {
                AG (value == 0)
            }
        """,
    )

    @Test
    fun `arithmetic beyond the evaluated integers is not folded`() = assertPatternDoesNotMatch(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            var value: int := 0
            init {
            }
            tran {
                value := 2147483647 + 1
            }
            prop {
                AG true
            }
        """,
    )

    @Test
    fun `arithmetic reaching the least int is not folded since it has no literal`() = assertPatternDoesNotMatch(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            var value: int := 0
            init {
            }
            tran {
                value := - 2147483647 - 1
            }
            prop {
                AG true
            }
        """,
    )

    @Test
    fun `real arithmetic with a negative result folds to a minus over a literal`() = assertPatternTransforms(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            var ratio: real := 0.0
            init {
            }
            tran {
                ratio := 1.5 - 4
            }
            prop {
                AG true
            }
        """,
        expected = """
            inlined oxsts of semantifyr::Anything
            var ratio: real := 0.0
            init {
            }
            tran {
                ratio := - 2.5
            }
            prop {
                AG true
            }
        """,
    )

    @Test
    fun `division by zero is not folded`() = assertPatternDoesNotMatch(
        pattern = pattern(),
        input = """
            inlined oxsts of semantifyr::Anything
            var value: int := 0
            init {
            }
            tran {
                value := 1 / 0
            }
            prop {
                AG true
            }
        """,
    )
}
