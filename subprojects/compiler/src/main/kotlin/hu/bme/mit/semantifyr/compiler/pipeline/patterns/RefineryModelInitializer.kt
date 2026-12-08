/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.expression.RedefinitionAwareReferenceResolver
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceCollector
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.NothingEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import tools.refinery.store.tuple.Tuple

class RefineryModelInitializer @Inject constructor(
    private val refinerySymbolProvider: RefinerySymbolProvider,
    private val instanceCollector: InstanceCollector,
    private val patternCollector: PatternCollector,
    private val redefinitionAwareReferenceResolver: RedefinitionAwareReferenceResolver,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val patternTypeResolver: PatternTypeResolver,
) {

    var featureBeingFilled: Declaration? = null
        private set

    fun initialize(model: RefineryModel) {
        val universe = model.instanceTree.rootInstance
        for ((classDeclaration, symbol) in refinerySymbolProvider.classSymbols) {
            val interpretation = model.model.getInterpretation(symbol)
            for (instance in instanceCollector.instancesOfType(universe, classDeclaration)) {
                interpretation.put(Tuple.of(model.nodeOf(instance)), true)
            }
        }
        for ((feature, symbol) in refinerySymbolProvider.linkSymbols) {
            val interpretation = model.model.getInterpretation(symbol)
            for (holder in patternCollector.holdersOf(feature, universe)) {
                for (held in instancesAt(holder, feature)) {
                    interpretation.put(linkKeyOf(model, feature, holder, held), true)
                }
            }
        }
        for ((feature, symbols) in refinerySymbolProvider.valueSymbols) {
            for (holder in patternCollector.holdersOf(feature, universe)) {
                val value = valueAt(holder, feature) ?: continue
                val symbol = symbols[RefineryValueConverter.kindOf(value)] ?: continue
                model.model.getInterpretation(symbol).put(valueKeyOf(model, feature, holder), value)
            }
        }
    }

    private fun linkKeyOf(
        model: RefineryModel,
        feature: FeatureDeclaration,
        holder: Instance,
        held: Instance,
    ): Tuple {
        if (patternTypeResolver.holderTypeOrNull(feature) == null) {
            return Tuple.of(model.nodeOf(held))
        }
        return Tuple.of(model.nodeOf(holder), model.nodeOf(held))
    }

    private fun valueKeyOf(
        model: RefineryModel,
        feature: FeatureDeclaration,
        holder: Instance,
    ): Tuple {
        if (patternTypeResolver.holderTypeOrNull(feature) == null) {
            return Tuple.of()
        }
        return Tuple.of(model.nodeOf(holder))
    }

    private fun instancesAt(
        instance: Instance,
        feature: FeatureDeclaration,
    ): Set<Instance> {
        val resolved = redefinitionAwareReferenceResolver.resolveOrNull(instance.domain, feature) ?: return emptySet()
        return when (val evaluation = evaluate(instance, resolved)) {
            is InstanceEvaluation -> evaluation.instances
            is NothingEvaluation -> emptySet()
            else -> sourceError(resolved, "Feature '${resolved.name}' does not evaluate to instances")
        }
    }

    private fun valueAt(
        instance: Instance,
        feature: FeatureDeclaration,
    ): Any? {
        val resolved = redefinitionAwareReferenceResolver.resolveOrNull(instance.domain, feature) as FeatureDeclaration?
        if (resolved?.expression == null) {
            return null
        }
        val declared = patternTypeResolver.heldTypeOrNull(feature)?.kind()
        return RefineryValueConverter.valueOrNull(evaluate(instance, resolved), declared, resolved)
    }

    private fun evaluate(
        instance: Instance,
        feature: Declaration,
    ): ExpressionEvaluation {
        featureBeingFilled = feature
        try {
            return compileTimeExpressionEvaluatorProvider.getEvaluator(instance).evaluateElement(feature)
        } catch (exception: EvaluationFailureException) {
            throw IllegalStateException(exception.message, exception)
        } finally {
            featureBeingFilled = null
        }
    }

}
