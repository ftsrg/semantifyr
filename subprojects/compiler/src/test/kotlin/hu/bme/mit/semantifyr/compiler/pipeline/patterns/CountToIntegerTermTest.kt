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

class CountToIntegerTermTest {

    @Test
    fun `a count converts to the integer of its value`() {
        val count = CountToIntegerTerm(ConstantTerm(Int::class.javaObjectType, 3)).evaluate(Valuation.empty())

        assertThat(count).isEqualTo(BigInteger.valueOf(3))
    }

    @Test
    fun `a substituted term converts its new count`() {
        val count = Variable.of("count", Int::class.javaObjectType)
        val newCount = count.renew()

        val substituted = CountToIntegerTerm(count).substitute(Substitution.builder().put(count, newCount).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newCount, 3).build())).isEqualTo(BigInteger.valueOf(3))
    }

}
