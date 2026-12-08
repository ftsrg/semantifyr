/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.BinaryTerm
import tools.refinery.logic.term.Term

class RealDivisionTerm(
    left: Term<Double>,
    right: Term<Double>,
) : BinaryTerm<Double, Double, Double>(Double::class.javaObjectType, Double::class.javaObjectType, Double::class.javaObjectType, left, right) {

    override fun doEvaluate(
        left: Double,
        right: Double,
    ): Double? {
        if (right == 0.0) {
            return null
        }
        return left / right
    }

    override fun constructWithSubTerms(
        newLeft: Term<Double>,
        newRight: Term<Double>,
    ): Term<Double> {
        return RealDivisionTerm(newLeft, newRight)
    }

    override fun toString(): String {
        return "($left / $right)"
    }

}
