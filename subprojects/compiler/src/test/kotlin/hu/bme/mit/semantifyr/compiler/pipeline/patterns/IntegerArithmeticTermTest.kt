/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import tools.refinery.logic.equality.LiteralEqualityHelper
import tools.refinery.logic.equality.LiteralHashCodeHelper
import tools.refinery.logic.substitution.Substitution
import tools.refinery.logic.term.ConstantTerm
import tools.refinery.logic.term.Variable
import tools.refinery.logic.valuation.Valuation
import java.math.BigInteger

class IntegerArithmeticTermTest {

    @Test
    fun `integers are computed exactly beyond 32 bits`() {
        val billions = BigInteger.valueOf(2_000_000_000)

        val values = listOf(
            ArithmeticOp.ADD,
            ArithmeticOp.SUB,
            ArithmeticOp.MUL,
        ).map {
            valueOf(it, billions, billions.negate())
        }

        assertThat(values).containsExactly(
            BigInteger.ZERO,
            BigInteger("4000000000"),
            BigInteger("-4000000000000000000"),
        )
    }

    @Test
    fun `an integer division truncates toward zero`() {
        assertThat(valueOf(ArithmeticOp.DIV, BigInteger.valueOf(-7), BigInteger.TWO)).isEqualTo(BigInteger.valueOf(-3))
    }

    @Test
    fun `a division by zero has no value`() {
        assertThat(valueOf(ArithmeticOp.DIV, BigInteger.ONE, BigInteger.ZERO)).isNull()
    }

    @Test
    fun `terms of the same operator are equal, and terms of different operators are not`() {
        val size = Variable.of("size", BigInteger::class.java)
        val one = ConstantTerm(BigInteger::class.java, BigInteger.ONE)
        val plus = IntegerArithmeticTerm(ArithmeticOp.ADD, size, one)
        val samePlus = IntegerArithmeticTerm(ArithmeticOp.ADD, size, one)
        val minus = IntegerArithmeticTerm(ArithmeticOp.SUB, size, one)

        assertThat(plus.equalsWithSubstitution(LiteralEqualityHelper.DEFAULT, samePlus)).isTrue()
        assertThat(plus.hashCodeWithSubstitution(LiteralHashCodeHelper.DEFAULT)).isEqualTo(samePlus.hashCodeWithSubstitution(LiteralHashCodeHelper.DEFAULT))
        assertThat(plus.equalsWithSubstitution(LiteralEqualityHelper.DEFAULT, minus)).isFalse()
    }

    @Test
    fun `a substituted term keeps its operator`() {
        val left = Variable.of("left", BigInteger::class.java)
        val right = Variable.of("right", BigInteger::class.java)
        val newLeft = left.renew()
        val newRight = right.renew()

        val substituted = IntegerArithmeticTerm(ArithmeticOp.SUB, left, right).substitute(Substitution.builder().put(left, newLeft).put(right, newRight).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newLeft, BigInteger.valueOf(5)).put(newRight, BigInteger.TWO).build())).isEqualTo(BigInteger.valueOf(3))
    }

    private fun valueOf(
        operator: ArithmeticOp,
        left: BigInteger,
        right: BigInteger,
    ): BigInteger? {
        val term = IntegerArithmeticTerm(operator, ConstantTerm(BigInteger::class.java, left), ConstantTerm(BigInteger::class.java, right))
        return term.evaluate(Valuation.empty())
    }

}
