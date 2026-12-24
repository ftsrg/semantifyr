/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.Term
import tools.refinery.logic.term.UnaryTerm
import java.math.BigInteger

class IntegerNegationTerm(
    body: Term<BigInteger>,
) : UnaryTerm<BigInteger, BigInteger>(BigInteger::class.java, BigInteger::class.java, body) {

    override fun doEvaluate(value: BigInteger): BigInteger {
        return value.negate()
    }

    override fun constructWithBody(newBody: Term<BigInteger>): Term<BigInteger> {
        return IntegerNegationTerm(newBody)
    }

    override fun toString(): String {
        return "-$body"
    }

}
