/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.expression.CallableEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.utils.evaluationFailure
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration

class PatternRelation(
    private val pattern: PatternDeclaration,
    private val patternEvaluator: PatternEvaluator,
    private val patternTypes: PatternTypes,
) : CallableEvaluation {

    override val parameters: List<ParameterDeclaration>
        get() = pattern.parameters

    override fun apply(
        arguments: List<ExpressionEvaluation>,
        call: CallSuffixExpression,
    ): ExpressionEvaluation {
        val values = pattern.parameters.mapIndexed { index, parameter ->
            val expected = patternTypes.parameterTypeOrNull(parameter)?.kind()
            PatternValues.valueOrNull(arguments[index], expected, call) ?: evaluationFailure(call, "The argument of '${parameter.name}' is nothing")
        }
        return BooleanEvaluation(patternEvaluator.holds(pattern, values, call))
    }

}
