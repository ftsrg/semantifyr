/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.refinery.logic.substitution.Substitution
import tools.refinery.logic.term.ConstantTerm
import tools.refinery.logic.term.Variable
import tools.refinery.logic.valuation.Valuation

class RealDivisionTermTest {

    @Test
    fun `a real is divided by a nonzero real`() {
        assertThat(quotientOf(1.0, 4.0)).isEqualTo(0.25)
    }

    @Test
    fun `a division by zero or by negative zero has no value`() {
        assertThat(quotientOf(1.0, 0.0)).isNull()
        assertThat(quotientOf(1.0, -0.0)).isNull()
    }

    @Test
    fun `a substituted term divides its new operands`() {
        val left = Variable.of("left", Double::class.javaObjectType)
        val right = Variable.of("right", Double::class.javaObjectType)
        val newLeft = left.renew()
        val newRight = right.renew()

        val substituted = RealDivisionTerm(left, right).substitute(Substitution.builder().put(left, newLeft).put(right, newRight).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newLeft, 1.0).put(newRight, 4.0).build())).isEqualTo(0.25)
    }

    private fun quotientOf(
        dividend: Double,
        divisor: Double,
    ): Double? {
        val type = Double::class.javaObjectType
        return RealDivisionTerm(ConstantTerm(type, dividend), ConstantTerm(type, divisor)).evaluate(Valuation.empty())
    }

}
