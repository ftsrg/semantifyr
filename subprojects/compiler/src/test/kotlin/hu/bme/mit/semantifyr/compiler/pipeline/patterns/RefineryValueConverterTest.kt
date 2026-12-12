/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EnumLiteralEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.NothingEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RealEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.StringEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import java.math.BigInteger

class RefineryValueConverterTest {

    private val location = OxstsFactory.eINSTANCE.createLiteralInteger()

    private val literal = OxstsFactory.eINSTANCE.createEnumLiteral()

    private val root = Instance(mock(), parent = null, tree = mock())

    @Test
    fun `an integer read as a real is a real, and read as an integer an exact integer`() {
        assertThat(RefineryValueConverter.valueOrNull(IntegerEvaluation(2), PatternType.Kind.REAL, location)).isEqualTo(2.0)
        assertThat(RefineryValueConverter.valueOrNull(IntegerEvaluation(2), PatternType.Kind.INT, location)).isEqualTo(BigInteger.TWO)
    }

    @Test
    fun `nothing is no value`() {
        assertThat(RefineryValueConverter.valueOrNull(NothingEvaluation.INSTANCE, PatternType.Kind.INT, location)).isNull()
    }

    @Test
    fun `a negative zero is stored as zero`() {
        assertThat(RefineryValueConverter.valueOrNull(RealEvaluation(-0.0), PatternType.Kind.REAL, location)).isEqualTo(0.0)
    }

    @Test
    fun `an instance evaluation is its one instance, and several instances are refused`() {
        val first = Instance(mock(), parent = root, tree = mock())
        val second = Instance(mock(), parent = root, tree = mock())

        assertThat(RefineryValueConverter.valueOrNull(InstanceEvaluation(first), null, location)).isSameAs(first)
        assertThatThrownBy {
            RefineryValueConverter.valueOrNull(InstanceEvaluation(setOf(first, second)), null, location)
        }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `a pattern constant is the value of its literal`() {
        val literals = listOf(
            OxstsFactory.eINSTANCE.createLiteralInteger().also {
                it.value = 2
            },
            OxstsFactory.eINSTANCE.createLiteralReal().also {
                it.value = 1.5
            },
            OxstsFactory.eINSTANCE.createLiteralBoolean().also {
                it.isValue = true
            },
            OxstsFactory.eINSTANCE.createLiteralString().also {
                it.value = "on"
            },
            OxstsFactory.eINSTANCE.createElementReference().also {
                it.element = literal
            },
        )

        val values = literals.map {
            RefineryValueConverter.valueOfLiteral(it)
        }

        assertThat(values).containsExactly(BigInteger.TWO, 1.5, true, "on", literal)
    }

    @Test
    fun `a pattern value is the evaluation of its kind`() {
        val values = listOf(BigInteger.TWO, 1.5, true, "on", literal)

        val evaluations = values.map {
            RefineryValueConverter.evaluationOf(it)
        }

        assertThat(evaluations).containsExactly(IntegerEvaluation(2), RealEvaluation(1.5), BooleanEvaluation(true), StringEvaluation("on"), EnumLiteralEvaluation(literal))
        assertThat((RefineryValueConverter.evaluationOf(root) as InstanceEvaluation).instances).containsExactly(root)
    }

    @Test
    fun `reals are equal by IEEE equality and other values by equals`() {
        assertThat(RefineryValueConverter.equalValues(-0.0, 0.0)).isTrue()
        assertThat(RefineryValueConverter.equalValues(Double.NaN, Double.NaN)).isFalse()
        assertThat(RefineryValueConverter.equalValues(BigInteger.TWO, BigInteger.valueOf(2))).isTrue()
        assertThat(RefineryValueConverter.equalValues(BigInteger.TWO, 2.0)).isFalse()
    }

    @Test
    fun `every value is of its kind's class, and an instance is a node`() {
        val values = listOf(BigInteger.ONE, 1.5, true, "on", literal)

        val kinds = values.map {
            RefineryValueConverter.kindOf(it)
        }

        assertThat(kinds).containsExactly(PatternType.Kind.INT, PatternType.Kind.REAL, PatternType.Kind.BOOL, PatternType.Kind.STRING, PatternType.Kind.ENUM)
        assertThat(values).allSatisfy {
            assertThat(it).isInstanceOf(RefineryValueConverter.valueClassOf(RefineryValueConverter.kindOf(it)))
        }
        assertThat(RefineryValueConverter.kindOf(root)).isEqualTo(PatternType.Kind.NODE)
    }

}
