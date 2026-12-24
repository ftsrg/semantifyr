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

class IntegerToRealTermTest {

    @Test
    fun `an integer beyond 64 bits converts to the real of its value`() {
        val large = BigInteger.TEN.pow(20)

        val real = IntegerToRealTerm(ConstantTerm(BigInteger::class.java, large)).evaluate(Valuation.empty())

        assertThat(real).isEqualTo(1e20)
    }

    @Test
    fun `a substituted term converts its new body`() {
        val body = Variable.of("body", BigInteger::class.java)
        val newBody = body.renew()

        val substituted = IntegerToRealTerm(body).substitute(Substitution.builder().put(body, newBody).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newBody, BigInteger.TWO).build())).isEqualTo(2.0)
    }

}
