/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import tools.refinery.logic.term.ConstantTerm
import tools.refinery.logic.valuation.Valuation
import java.math.BigInteger

class CompiledTermTest {

    @Test
    fun `an integer term is read as a real, and a real term as itself`() {
        val integer = CompiledTerm(ConstantTerm(BigInteger::class.java, BigInteger.TWO), PatternType.Kind.INT)
        val real = CompiledTerm(ConstantTerm(Double::class.javaObjectType, 0.5), PatternType.Kind.REAL)

        assertThat(integer.toRealTerm().evaluate(Valuation.empty())).isEqualTo(2.0)
        assertThat(real.toRealTerm().evaluate(Valuation.empty())).isEqualTo(0.5)
    }

    @Test
    fun `a term that is no number is neither an integer nor a real`() {
        val text = CompiledTerm(ConstantTerm(String::class.java, "main"), PatternType.Kind.STRING)

        assertThatThrownBy {
            text.integerTerm()
        }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy {
            text.toRealTerm()
        }.isInstanceOf(IllegalStateException::class.java)
    }

}
