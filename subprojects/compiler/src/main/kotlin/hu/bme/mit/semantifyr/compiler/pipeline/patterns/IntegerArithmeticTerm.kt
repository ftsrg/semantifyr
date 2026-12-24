/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp
import tools.refinery.logic.equality.LiteralEqualityHelper
import tools.refinery.logic.equality.LiteralHashCodeHelper
import tools.refinery.logic.term.AnyTerm
import tools.refinery.logic.term.BinaryTerm
import tools.refinery.logic.term.Term
import java.math.BigInteger
import java.util.Objects

class IntegerArithmeticTerm(
    private val operator: ArithmeticOp,
    left: Term<BigInteger>,
    right: Term<BigInteger>,
) : BinaryTerm<BigInteger, BigInteger, BigInteger>(BigInteger::class.java, BigInteger::class.java, BigInteger::class.java, left, right) {

    override fun doEvaluate(
        left: BigInteger,
        right: BigInteger,
    ): BigInteger? {
        return when (operator) {
            ArithmeticOp.ADD -> left + right
            ArithmeticOp.SUB -> left - right
            ArithmeticOp.MUL -> left * right
            ArithmeticOp.DIV -> {
                if (right.signum() == 0) {
                    null
                } else {
                    left / right
                }
            }
        }
    }

    override fun equalsWithSubstitution(
        helper: LiteralEqualityHelper,
        other: AnyTerm,
    ): Boolean {
        return super.equalsWithSubstitution(helper, other) && operator == (other as IntegerArithmeticTerm).operator
    }

    override fun hashCodeWithSubstitution(helper: LiteralHashCodeHelper): Int {
        return Objects.hash(super.hashCodeWithSubstitution(helper), operator)
    }

    override fun constructWithSubTerms(
        newLeft: Term<BigInteger>,
        newRight: Term<BigInteger>,
    ): Term<BigInteger> {
        return IntegerArithmeticTerm(operator, newLeft, newRight)
    }

    override fun toString(): String {
        return "($left $operator $right)"
    }

}
