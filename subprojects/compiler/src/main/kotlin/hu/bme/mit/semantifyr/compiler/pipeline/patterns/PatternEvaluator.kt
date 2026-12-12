/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition

class PatternEvaluator @AssistedInject constructor(
    @param:Assisted private val instance: Instance,
    private val refineryModelProvider: RefineryModelProvider,
) {

    private data class Request(
        val definition: PatternDefinition,
        val inputs: Map<NamedElement, Any>,
    )

    private val matches = HashMap<Request, List<PatternMatch>>()

    fun matchesOf(
        definition: PatternDefinition,
        inputs: Map<NamedElement, Any> = emptyMap(),
    ): List<PatternMatch> {
        return matches.getOrPut(Request(definition, inputs)) {
            val model = refineryModelProvider.getModel(instance.tree)
            model.compiledPatternOf(definition).matchesOf(model, instance, inputs)
        }
    }

    fun valuesOf(feature: FeatureDeclaration): Set<Instance> {
        return matchesOf(feature).mapTo(LinkedHashSet()) {
            it.arguments.last() as Instance
        }
    }

    fun holds(
        pattern: PatternDeclaration,
        arguments: List<ExpressionEvaluation>,
        call: CallSuffixExpression,
    ): Boolean {
        val compiledPattern = refineryModelProvider.getModel(instance.tree).compiledPatternOf(pattern)
        val values = compiledPattern.parameters.mapIndexed { index, parameter ->
            RefineryValueConverter.valueOrNull(arguments[index], parameter.type().kind(), call) ?: sourceError(call, "The argument of '${parameter.variable().name}' is nothing")
        }
        val inputs = LinkedHashMap<NamedElement, Any>()
        for ((parameter, value) in compiledPattern.parameters.zip(values)) {
            if (parameter.variable() in compiledPattern.inputSymbols) {
                inputs[parameter.variable()] = value
            }
        }
        return matchesOf(pattern, inputs).any { match ->
            match.arguments.zip(values).all {
                RefineryValueConverter.equalValues(it.first, it.second)
            }
        }
    }

    interface Factory {
        fun create(instance: Instance): PatternEvaluator
    }

}
