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

class DataRowStartTermTest {

    @Test
    fun `a row starts with its value`() {
        val row = DataRowStartTerm(BigInteger::class.java, ConstantTerm(BigInteger::class.java, BigInteger.TWO)).evaluate(Valuation.empty())

        assertThat(row).isEqualTo(DataRow(listOf(BigInteger.TWO)))
    }

    @Test
    fun `a substituted term starts a row with its new value`() {
        val value = Variable.of("value", String::class.java)
        val newValue = value.renew()

        val substituted = DataRowStartTerm(String::class.java, value).substitute(Substitution.builder().put(value, newValue).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newValue, "main").build())).isEqualTo(DataRow(listOf("main")))
    }

}
