/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.Term
import tools.refinery.logic.term.UnaryTerm
import java.math.BigInteger

class IntegerToRealTerm(
    body: Term<BigInteger>,
) : UnaryTerm<Double, BigInteger>(Double::class.javaObjectType, BigInteger::class.java, body) {

    override fun doEvaluate(value: BigInteger): Double {
        return value.toDouble()
    }

    override fun constructWithBody(newBody: Term<BigInteger>): Term<Double> {
        return IntegerToRealTerm(newBody)
    }

    override fun toString(): String {
        return "real($body)"
    }

}
