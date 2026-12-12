/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.Term
import tools.refinery.logic.term.UnaryTerm
import java.math.BigInteger

class CountToIntegerTerm(
    body: Term<Int>,
) : UnaryTerm<BigInteger, Int>(BigInteger::class.java, Int::class.javaObjectType, body) {

    override fun doEvaluate(value: Int): BigInteger {
        return BigInteger.valueOf(value.toLong())
    }

    override fun constructWithBody(newBody: Term<Int>): Term<BigInteger> {
        return CountToIntegerTerm(newBody)
    }

    override fun toString(): String {
        return body.toString()
    }

}
