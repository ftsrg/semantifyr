/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.expression

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.parentSequence
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.oxsts.lang.semantics.FeatureSubSettersFinder
import hu.bme.mit.semantifyr.oxsts.lang.semantics.OppositeHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind

class FeatureEvaluator(
    private val featureSubSettersFinder: FeatureSubSettersFinder,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val oppositeHandler: OppositeHandler,
    private val redefinitionAwareReferenceResolver: RedefinitionAwareReferenceResolver,
    private val patternEvaluatorProvider: PatternEvaluatorProvider,
) {

    fun evaluateFeature(
        instance: Instance,
        featureDeclaration: FeatureDeclaration,
    ): ExpressionEvaluation {
        if (OxstsUtils.isTypedByData(featureDeclaration)) {
            return evaluateDataFeature(instance, featureDeclaration)
        }

        return evaluateInstanceFeature(instance, featureDeclaration)
    }

    private fun evaluateDataFeature(
        instance: Instance,
        featureDeclaration: FeatureDeclaration,
    ): ExpressionEvaluation {
        return compileTimeExpressionEvaluatorProvider.evaluate(instance, featureDeclaration.expression)
    }

    private fun evaluateInstanceFeature(
        instance: Instance,
        featureDeclaration: FeatureDeclaration,
    ): ExpressionEvaluation {
        return when (featureDeclaration.kind) {
            FeatureKind.REFERENCE -> evaluateReferenceFeature(instance, featureDeclaration)
            FeatureKind.CONTAINMENT,
            FeatureKind.CONTAINER,
            -> evaluateContainmentFeature(instance, featureDeclaration)
            FeatureKind.DERIVED -> evaluateDerivedFeature(instance, featureDeclaration)
            FeatureKind.FEATURE -> evaluateAbstractFeature(instance, featureDeclaration)
        }
    }

    private fun evaluateAbstractFeature(
        instance: Instance,
        featureDeclaration: FeatureDeclaration,
    ): ExpressionEvaluation {
        val subSetters = featureSubSettersFinder.getSubSetters(instance.domain, featureDeclaration)
        if (subSetters.isEmpty()) {
            sourceError(featureDeclaration, "Abstract feature '${featureDeclaration.name}' is neither redefined nor subsetted, so it cannot be evaluated")
        }

        val instances = mutableSetOf<Instance>()

        for (feature in subSetters) {
            val evaluation = evaluateFeature(instance, feature)
            check(evaluation is InstanceEvaluation)
            instances += evaluation.instances
        }

        return InstanceEvaluation(instances)
    }

    private fun evaluateReferenceFeature(
        instance: Instance,
        featureDeclaration: FeatureDeclaration,
    ): ExpressionEvaluation {
        if (featureDeclaration.expression != null) {
            return compileTimeExpressionEvaluatorProvider.evaluate(instance, featureDeclaration.expression)
        }

        val instances = mutableSetOf<Instance>()

        for (feature in featureSubSettersFinder.getSubSetters(instance.domain, featureDeclaration)) {
            val evaluation = evaluateFeature(instance, feature)
            check(evaluation is InstanceEvaluation)
            instances += evaluation.instances
        }

        return InstanceEvaluation(instances)
    }

    private fun evaluateContainmentFeature(
        instance: Instance,
        featureDeclaration: FeatureDeclaration,
    ): ExpressionEvaluation {
        val instances = instance.instancesAt(featureDeclaration).toMutableSet()

        for (feature in featureSubSettersFinder.getSubSetters(instance.domain, featureDeclaration)) {
            val evaluation = evaluateFeature(instance, feature)
            check(evaluation is InstanceEvaluation)
            instances += evaluation.instances
        }

        return InstanceEvaluation(instances)
    }

    private fun evaluateDerivedFeature(
        instance: Instance,
        featureDeclaration: FeatureDeclaration,
    ): ExpressionEvaluation {
        if (OxstsUtils.isDerivedByPattern(featureDeclaration)) {
            return InstanceEvaluation(patternEvaluatorProvider.getEvaluator(instance, featureDeclaration).valuesOf(featureDeclaration))
        }
        val opposite = oppositeHandler.getOppositeFeature(featureDeclaration)
            ?: sourceError(featureDeclaration, "Derived feature '${featureDeclaration.name}' has neither an opposite nor a pattern")

        return evaluateOppositeDerivedFeature(instance, opposite)
    }

    private fun evaluateOppositeDerivedFeature(
        instance: Instance,
        opposite: FeatureDeclaration,
    ): ExpressionEvaluation {
        val rootInstance = instance.parentSequence().last()
        val allInstances = rootInstance.treeSequence()
        val oppositeInstances = allInstances
            .filter {
                val resolved = redefinitionAwareReferenceResolver.resolveOrNull(it.domain, opposite) ?: return@filter false
                val evaluator = compileTimeExpressionEvaluatorProvider.getEvaluator(it)
                val evaluation = evaluator.evaluate(OxstsFactory.createElementReference(resolved))

                if (evaluation is InstanceEvaluation) {
                    evaluation.instances.contains(instance)
                } else {
                    false
                }
            }.toSet()

        return InstanceEvaluation(oppositeInstances)
    }
}
