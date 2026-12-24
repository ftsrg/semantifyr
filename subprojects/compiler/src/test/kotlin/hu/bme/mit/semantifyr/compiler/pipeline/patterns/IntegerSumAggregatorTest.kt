/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

class IntegerSumAggregatorTest {

    @Test
    fun `the sum of no values is zero`() {
        assertThat(IntegerSumAggregator.getEmptyResult()).isEqualTo(BigInteger.ZERO)
    }

    @Test
    fun `a sum is exact beyond 32 bits and a removed value leaves it`() {
        val billions = BigInteger.valueOf(2_000_000_000)

        val sum = IntegerSumAggregator.add(IntegerSumAggregator.add(IntegerSumAggregator.getEmptyResult(), billions), billions)
        val removed = IntegerSumAggregator.remove(sum, billions)

        assertThat(sum).isEqualTo(BigInteger("4000000000"))
        assertThat(removed).isEqualTo(billions)
    }

}
