/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EnumLiteralEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.NothingEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RealEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.StringEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralReal
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralString
import org.eclipse.emf.ecore.EObject
import java.math.BigInteger

object RefineryValueConverter {

    fun valueClassOf(kind: PatternType.Kind): Class<Any> {
        val valueClass = when (kind) {
            PatternType.Kind.INT -> BigInteger::class.java
            PatternType.Kind.REAL -> Double::class.javaObjectType
            PatternType.Kind.BOOL -> Boolean::class.javaObjectType
            PatternType.Kind.STRING -> String::class.java
            PatternType.Kind.ENUM -> EnumLiteral::class.java
            PatternType.Kind.NODE,
            PatternType.Kind.ANY,
            -> error("A $kind has no single value class")
        }
        @Suppress("UNCHECKED_CAST")
        return valueClass as Class<Any>
    }

    fun valueOfLiteral(literal: Expression): Any {
        return when (literal) {
            is LiteralInteger -> BigInteger.valueOf(literal.value.toLong())
            is LiteralReal -> literal.value
            is LiteralBoolean -> literal.isValue
            is LiteralString -> literal.value
            is ElementReference -> literal.element as EnumLiteral
            else -> error("A pattern constant is a literal, not ${literal.eClass().name}")
        }
    }

    fun valueOrNull(
        evaluation: ExpressionEvaluation,
        expected: PatternType.Kind?,
        location: EObject,
    ): Any? {
        return when (evaluation) {
            is NothingEvaluation -> null
            is InstanceEvaluation -> evaluation.instances.singleOrNull() ?: sourceError(location, "This expression is not evaluable to a single instance!")
            is IntegerEvaluation -> {
                if (expected == PatternType.Kind.REAL) {
                    evaluation.value.toDouble()
                } else {
                    BigInteger.valueOf(evaluation.value.toLong())
                }
            }
            // -0.0 + 0.0 is 0.0, which the store joins with 0.0 by equals
            is RealEvaluation -> evaluation.value + 0.0
            is BooleanEvaluation -> evaluation.value
            is StringEvaluation -> evaluation.value
            is EnumLiteralEvaluation -> evaluation.literal
            else -> sourceError(location, "A pattern reads an instance or a single value, not ${evaluation.javaClass.simpleName}")
        }
    }

    fun equalValues(
        left: Any,
        right: Any,
    ): Boolean {
        if (left is Double && right is Double) {
            // on two Doubles, == is IEEE equality, unlike equals: -0.0 equals 0.0 and NaN equals nothing
            return left == right
        }
        return left == right
    }

    fun evaluationOf(value: Any): ExpressionEvaluation {
        return when (value) {
            is Instance -> InstanceEvaluation(value)
            is BigInteger -> IntegerEvaluation(value.intValueExact())
            is Double -> RealEvaluation(value)
            is Boolean -> BooleanEvaluation(value)
            is String -> StringEvaluation(value)
            is EnumLiteral -> EnumLiteralEvaluation(value)
            else -> error("A pattern value is an instance or a literal value, not ${value.javaClass.simpleName}")
        }
    }

    fun kindOf(value: Any): PatternType.Kind {
        return PatternType.Kind.concreteValues().firstOrNull {
            valueClassOf(it).isInstance(value)
        } ?: PatternType.Kind.NODE
    }

}
