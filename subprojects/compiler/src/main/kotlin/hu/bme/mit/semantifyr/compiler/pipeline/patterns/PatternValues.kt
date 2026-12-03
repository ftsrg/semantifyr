/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.utils.evaluationFailure
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.Kind
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EnumLiteralEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.NothingEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RealEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.StringEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral
import org.eclipse.emf.ecore.EObject
import java.math.BigInteger

object PatternValues {

    fun valueOrNull(
        evaluation: ExpressionEvaluation,
        expected: Kind?,
        reader: EObject,
    ): Any? {
        return when (evaluation) {
            is NothingEvaluation -> null
            is InstanceEvaluation -> evaluation.instances.singleOrNull() ?: evaluationFailure(reader, "This expression is not evaluable to a single instance!")
            is IntegerEvaluation -> {
                if (expected == Kind.REAL) {
                    evaluation.value.toDouble()
                } else {
                    BigInteger.valueOf(evaluation.value.toLong())
                }
            }
            is RealEvaluation -> evaluation.value
            is BooleanEvaluation -> evaluation.value
            is StringEvaluation -> evaluation.value
            is EnumLiteralEvaluation -> evaluation.literal
            else -> evaluationFailure(reader, "A pattern reads an instance or a single value, not ${evaluation.javaClass.simpleName}")
        }
    }

    fun kindOf(value: Any): Kind {
        return when (value) {
            is BigInteger -> Kind.INT
            is Double -> Kind.REAL
            is Boolean -> Kind.BOOL
            is String -> Kind.STRING
            is EnumLiteral -> Kind.ENUM
            else -> Kind.NODE
        }
    }

}
