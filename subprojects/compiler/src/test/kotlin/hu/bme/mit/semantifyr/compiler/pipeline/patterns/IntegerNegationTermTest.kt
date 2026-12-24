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
import java.math.BigInteger

class IntegerNegationTermTest {

    @Test
    fun `the negation of the least 32-bit integer is exact`() {
        val least = BigInteger.valueOf(Int.MIN_VALUE.toLong())

        val negated = IntegerNegationTerm(ConstantTerm(BigInteger::class.java, least)).evaluate(Valuation.empty())

        assertThat(negated).isEqualTo(BigInteger("2147483648"))
    }

    @Test
    fun `a substituted term negates its new body`() {
        val body = Variable.of("body", BigInteger::class.java)
        val newBody = body.renew()

        val substituted = IntegerNegationTerm(body).substitute(Substitution.builder().put(body, newBody).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newBody, BigInteger.TWO).build())).isEqualTo(BigInteger.valueOf(-2))
    }

}
