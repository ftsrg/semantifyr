/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.refinery.logic.equality.LiteralEqualityHelper
import tools.refinery.logic.substitution.Substitution
import tools.refinery.logic.term.ConstantTerm
import tools.refinery.logic.term.Variable
import tools.refinery.logic.valuation.Valuation

class RealComparisonTermTest {

    @Test
    fun `negative zero equals zero and is not below it`() {
        assertThat(holds(ComparisonOp.EQ, -0.0, 0.0)).isTrue()
        assertThat(holds(ComparisonOp.NOT_EQ, -0.0, 0.0)).isFalse()
        assertThat(holds(ComparisonOp.LESS, -0.0, 0.0)).isFalse()
    }

    @Test
    fun `NaN equals nothing, itself included, and is ordered with nothing`() {
        assertThat(holds(ComparisonOp.EQ, Double.NaN, Double.NaN)).isFalse()
        assertThat(holds(ComparisonOp.NOT_EQ, Double.NaN, Double.NaN)).isTrue()
        assertThat(holds(ComparisonOp.LESS, Double.NaN, 1.0)).isFalse()
        assertThat(holds(ComparisonOp.GREATER_EQ, Double.NaN, 1.0)).isFalse()
    }

    @Test
    fun `terms of different operators are not equal`() {
        val level = Variable.of("level", Double::class.javaObjectType)
        val zero = ConstantTerm(Double::class.javaObjectType, 0.0)

        val equal = RealComparisonTerm(ComparisonOp.LESS, level, zero).equalsWithSubstitution(LiteralEqualityHelper.DEFAULT, RealComparisonTerm(ComparisonOp.GREATER, level, zero))

        assertThat(equal).isFalse()
    }

    @Test
    fun `a substituted term keeps its operator`() {
        val left = Variable.of("left", Double::class.javaObjectType)
        val right = Variable.of("right", Double::class.javaObjectType)
        val newLeft = left.renew()
        val newRight = right.renew()

        val substituted = RealComparisonTerm(ComparisonOp.LESS, left, right).substitute(Substitution.builder().put(left, newLeft).put(right, newRight).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newLeft, 1.0).put(newRight, 2.0).build())).isTrue()
    }

    private fun holds(
        operator: ComparisonOp,
        left: Double,
        right: Double,
    ): Boolean? {
        val type = Double::class.javaObjectType
        return RealComparisonTerm(operator, ConstantTerm(type, left), ConstantTerm(type, right)).evaluate(Valuation.empty())
    }

}
