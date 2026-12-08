/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import tools.refinery.logic.term.StatelessAggregator
import java.math.BigInteger

object IntegerSumAggregator : StatelessAggregator<BigInteger, BigInteger> {

    override fun getResultType(): Class<BigInteger> {
        return BigInteger::class.java
    }

    override fun getInputType(): Class<BigInteger> {
        return BigInteger::class.java
    }

    override fun getEmptyResult(): BigInteger {
        return BigInteger.ZERO
    }

    override fun add(
        current: BigInteger,
        value: BigInteger,
    ): BigInteger {
        return current + value
    }

    override fun remove(
        current: BigInteger,
        value: BigInteger,
    ): BigInteger {
        return current - value
    }

}
