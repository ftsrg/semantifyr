/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeCompatibility
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CastExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

@CompilationScoped
class CastValueChecker @Inject constructor(
    private val expressionTypeEvaluatorProvider: ExpressionTypeEvaluatorProvider,
    private val typeCompatibility: TypeCompatibility,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
) {

    private data class ReadVariable(
        val declaration: VariableDeclaration,
        val holder: Instance?,
    )

    private class VariableCast(
        val variable: ReadVariable,
        val castType: TypeEvaluation,
        val cast: CastExpression,
    )

    private val variableCasts = mutableListOf<VariableCast>()

    fun checkExpandedBody(
        body: Expression,
        castType: TypeEvaluation,
        cast: CastExpression,
        rootInstance: Instance,
    ) {
        val bodyType = typeOrNull(body) ?: return
        if (!typeCompatibility.isAny(bodyType, body)) {
            if (!typeCompatibility.isComparable(bodyType, castType, body)) {
                sourceError(cast, "The value of the cast to ${nameOf(castType)} is of type ${nameOf(bodyType)}.")
            }
            return
        }
        val variable = readVariableOrNull(body, rootInstance) ?: return
        variableCasts += VariableCast(variable, castType, cast)
    }

    // the check does not follow the control flow, so any written value may reach the cast
    fun checkVariableCasts(inlinedOxsts: InlinedOxsts, rootInstance: Instance) {
        if (variableCasts.isEmpty()) {
            return
        }
        val writtenValues = writtenValuesOf(inlinedOxsts, rootInstance)
        for (variableCast in variableCasts) {
            val variable = variableCast.variable
            val values = writtenValues[variable].orEmpty() + listOfNotNull(variable.declaration.expression)
            for (value in values) {
                val valueType = typeOrNull(value) ?: continue
                if (typeCompatibility.isAny(valueType, value) || typeCompatibility.isComparable(valueType, variableCast.castType, value)) {
                    continue
                }
                sourceError(
                    variableCast.cast,
                    "The value of the cast to ${nameOf(variableCast.castType)} reads '${variable.declaration.name}', which is assigned a value of type ${nameOf(valueType)}.",
                )
            }
        }
        variableCasts.clear()
    }

    private fun writtenValuesOf(inlinedOxsts: InlinedOxsts, rootInstance: Instance): Map<ReadVariable, List<Expression>> {
        val writtenValues = mutableMapOf<ReadVariable, MutableList<Expression>>()
        for (assignment in inlinedOxsts.eAllOfType<AssignmentOperation>()) {
            val variable = readVariableOrNull(assignment.reference, rootInstance) ?: continue
            writtenValues.getOrPut(variable) {
                mutableListOf()
            } += assignment.expression
        }
        return writtenValues
    }

    private fun typeOrNull(expression: Expression): TypeEvaluation? {
        return try {
            expressionTypeEvaluatorProvider.evaluate(expression)
        } catch (_: EvaluationFailureException) {
            null
        }
    }

    private fun readVariableOrNull(expression: Expression, rootInstance: Instance): ReadVariable? {
        return when (expression) {
            is ElementReference -> {
                val local = expression.element as? LocalVarDeclarationOperation ?: return null
                ReadVariable(local, null)
            }
            is NavigationSuffixExpression -> {
                val variable = expression.member as? VariableDeclaration ?: return null
                if (variable.eContainer() is RecordDeclaration) {
                    return null
                }
                val holder = try {
                    compileTimeExpressionEvaluatorProvider.getEvaluator(rootInstance).evaluateSingleInstanceOrNull(expression.primary)
                } catch (_: EvaluationFailureException) {
                    null
                } ?: return null
                ReadVariable(variable, holder)
            }
            else -> null
        }
    }

    private fun nameOf(type: TypeEvaluation): String {
        return type.domain?.name ?: "<unknown>"
    }

}
