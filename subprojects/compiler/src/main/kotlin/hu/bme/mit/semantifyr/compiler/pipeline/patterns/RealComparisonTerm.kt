/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import tools.refinery.logic.equality.LiteralEqualityHelper
import tools.refinery.logic.equality.LiteralHashCodeHelper
import tools.refinery.logic.term.AnyTerm
import tools.refinery.logic.term.BinaryTerm
import tools.refinery.logic.term.Term
import java.util.Objects

class RealComparisonTerm(
    private val operator: ComparisonOp,
    left: Term<Double>,
    right: Term<Double>,
) : BinaryTerm<Boolean, Double, Double>(Boolean::class.javaObjectType, Double::class.javaObjectType, Double::class.javaObjectType, left, right) {

    override fun doEvaluate(
        left: Double,
        right: Double,
    ): Boolean {
        return when (operator) {
            ComparisonOp.LESS -> left < right
            ComparisonOp.LESS_EQ -> left <= right
            ComparisonOp.GREATER -> left > right
            ComparisonOp.GREATER_EQ -> left >= right
            ComparisonOp.EQ -> left == right
            ComparisonOp.NOT_EQ -> left != right
        }
    }

    override fun equalsWithSubstitution(
        helper: LiteralEqualityHelper,
        other: AnyTerm,
    ): Boolean {
        return super.equalsWithSubstitution(helper, other) && operator == (other as RealComparisonTerm).operator
    }

    override fun hashCodeWithSubstitution(helper: LiteralHashCodeHelper): Int {
        return Objects.hash(super.hashCodeWithSubstitution(helper), operator)
    }

    override fun constructWithSubTerms(
        newLeft: Term<Double>,
        newRight: Term<Double>,
    ): Term<Boolean> {
        return RealComparisonTerm(operator, newLeft, newRight)
    }

    override fun toString(): String {
        return "($left $operator $right)"
    }

}
