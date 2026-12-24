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

class DataRowAppendTermTest {

    @Test
    fun `a value is appended at the end of a row`() {
        val row = ConstantTerm(DataRow::class.java, DataRow(listOf(BigInteger.TWO)))

        val appended = DataRowAppendTerm(String::class.java, row, ConstantTerm(String::class.java, "main")).evaluate(Valuation.empty())

        assertThat(appended).isEqualTo(DataRow(listOf(BigInteger.TWO, "main")))
    }

    @Test
    fun `a substituted term appends its new value`() {
        val row = Variable.of("row", DataRow::class.java)
        val value = Variable.of("value", String::class.java)
        val newRow = row.renew()
        val newValue = value.renew()

        val substituted = DataRowAppendTerm(String::class.java, row, value).substitute(Substitution.builder().put(row, newRow).put(value, newValue).build())

        assertThat(substituted.evaluate(Valuation.builder().put(newRow, DataRow(listOf(BigInteger.TWO))).put(newValue, "main").build())).isEqualTo(DataRow(listOf(BigInteger.TWO, "main")))
    }

}
