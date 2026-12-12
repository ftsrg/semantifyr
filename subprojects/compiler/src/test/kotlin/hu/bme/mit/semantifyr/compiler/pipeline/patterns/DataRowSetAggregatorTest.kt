/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

class DataRowSetAggregatorTest {

    private val row = DataRow(listOf(BigInteger.TWO))

    @Test
    fun `a row added twice is reported once until it is removed twice`() {
        val aggregate = DataRowSetAggregator.createEmptyAggregate()

        aggregate.add(row)
        aggregate.add(DataRow(listOf(BigInteger.TWO)))
        val added = aggregate.result
        aggregate.remove(row)
        val removedOnce = aggregate.result
        aggregate.remove(DataRow(listOf(BigInteger.TWO)))

        assertThat(added.rows).containsExactly(row)
        assertThat(removedOnce.rows).containsExactly(row)
        assertThat(aggregate.isEmpty).isTrue()
    }

    @Test
    fun `a result stays as it was when rows change after it`() {
        val aggregate = DataRowSetAggregator.createEmptyAggregate()
        aggregate.add(row)
        val before = aggregate.result

        aggregate.add(DataRow(listOf(BigInteger.ONE)))

        assertThat(before.rows).containsExactly(row)
        assertThat(aggregate.result).isNotEqualTo(before)
    }

    @Test
    fun `a copy of an aggregate changes apart from it`() {
        val aggregate = DataRowSetAggregator.createEmptyAggregate()
        aggregate.add(row)

        val copy = aggregate.deepCopy()
        copy.remove(row)

        assertThat(aggregate.result.rows).containsExactly(row)
        assertThat(copy.isEmpty).isTrue()
    }

}
