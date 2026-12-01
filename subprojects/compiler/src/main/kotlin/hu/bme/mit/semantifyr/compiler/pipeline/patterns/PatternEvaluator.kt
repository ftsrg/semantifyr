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
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternValueTypes
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EnumLiteralEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.NothingEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RealEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.StringEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import tools.refinery.store.map.Cursor
import tools.refinery.store.model.Model
import tools.refinery.store.model.ModelStore
import tools.refinery.store.query.ModelQueryAdapter
import tools.refinery.store.query.interpreter.QueryInterpreterAdapter
import tools.refinery.store.tuple.Tuple
import kotlin.time.measureTime
import kotlin.time.measureTimedValue

class PatternEvaluator @Inject constructor(
    private val inheritanceHandler: InheritanceHandler,
    private val redefinitionAwareReferenceResolver: RedefinitionAwareReferenceResolver,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val patternValueTypes: PatternValueTypes,
) {

    private val logger by loggerFactory()

    fun evaluate(
        instanceTree: InstanceTree,
        patterns: Collection<PatternDeclaration>,
    ): PatternEvaluation {
        val instances = instanceTree.rootInstance.treeSequence().toList()
        val symbols = InstanceModelSymbols(patternValueTypes)
        val translator = PatternTranslator(symbols)
        val translationTime = measureTime {
            for (pattern in patterns) {
                translator.translate(pattern)
            }
        }

        val (store, storeTime) = measureTimedValue {
            ModelStore.builder()
                .symbols(symbols.symbols)
                .with(QueryInterpreterAdapter.builder().queries(translator.translatedQueries))
                .build()
        }

        val (model, modelTime) = measureTimedValue {
            store.createEmptyModel()
        }
        model.use {
            val (_, exportTime) = measureTimedValue {
                export(model, symbols, instances)
            }
            val (matches, matchTime) = measureTimedValue {
                val queryEngine = model.getAdapter(ModelQueryAdapter::class.java)
                queryEngine.flushChanges()
                val patternMatches = translator.translatedPatterns.mapValues { (_, query) ->
                    matchesOf(queryEngine.getResultSet(query).all, instances)
                }
                val functionConflicts = translator.translatedFunctionConflicts.mapValues { (_, query) ->
                    matchesOf(queryEngine.getResultSet(query).all, instances)
                }
                PatternEvaluation(patternMatches, functionConflicts)
            }
            logger.info { "Evaluated ${translator.translatedPatterns.size} pattern(s) over ${instances.size} instance(s) and ${symbols.symbols.size} symbol(s): translation ${translationTime.inWholeMilliseconds} ms, store ${storeTime.inWholeMilliseconds} ms, model ${modelTime.inWholeMilliseconds} ms, export ${exportTime.inWholeMilliseconds} ms, matching ${matchTime.inWholeMilliseconds} ms" }
            return matches
        }
    }

    private fun export(
        model: Model,
        symbols: InstanceModelSymbols,
        instances: List<Instance>,
    ) {
        val nodes = instances.withIndex().associate {
            it.value to it.index
        }
        val universe = instances.first()
        for (element in symbols.relationElements) {
            val interpretation = model.getInterpretation(symbols.relationViewOf(element).symbol)
            when (element) {
                is ClassDeclaration -> {
                    for (instance in instances) {
                        if (element in inheritanceHandler.getTransitiveSuperDomains(instance.domain)) {
                            interpretation.put(Tuple.of(nodes.getValue(instance)), true)
                        }
                    }
                }
                is FeatureDeclaration -> {
                    if (InstanceModelSymbols.isGlobal(element)) {
                        for (held in instancesAt(universe, element)) {
                            interpretation.put(Tuple.of(nodes.getValue(held)), true)
                        }
                    } else {
                        for (instance in holdersOf(element, instances)) {
                            for (held in instancesAt(instance, element)) {
                                interpretation.put(Tuple.of(nodes.getValue(instance), nodes.getValue(held)), true)
                            }
                        }
                    }
                }
            }
        }
        for (feature in symbols.dataFeatures) {
            val interpretation = model.getInterpretation(symbols.functionViewOf(feature).symbol)
            val kind = symbols.kindOf(feature)
            if (InstanceModelSymbols.isGlobal(feature)) {
                val value = valueAt(universe, feature, kind)
                if (value != null) {
                    interpretation.put(Tuple.of(), value)
                }
            } else {
                for (instance in holdersOf(feature, instances)) {
                    val value = valueAt(instance, feature, kind)
                    if (value != null) {
                        interpretation.put(Tuple.of(nodes.getValue(instance)), value)
                    }
                }
            }
        }
    }

    private fun holdersOf(
        feature: FeatureDeclaration,
        instances: List<Instance>,
    ): List<Instance> {
        val declaringDomain = feature.eContainer() as DomainDeclaration
        return instances.filter {
            hasDomain(it, declaringDomain)
        }
    }

    private fun instancesAt(
        instance: Instance,
        feature: FeatureDeclaration,
    ): Set<Instance> {
        val resolved = redefinitionAwareReferenceResolver.resolveOrNull(instance, feature) ?: return emptySet()
        return when (val evaluation = compileTimeExpressionEvaluatorProvider.getEvaluator(instance).evaluateElement(resolved)) {
            is InstanceEvaluation -> evaluation.instances
            is NothingEvaluation -> emptySet()
            else -> sourceError(resolved, "Feature '${resolved.name}' does not evaluate to instances")
        }
    }

    // a value is absent where the feature is unbound, bound to nothing, or bound to no compile-time constant
    private fun valueAt(
        instance: Instance,
        feature: FeatureDeclaration,
        kind: PatternValueTypes.Kind,
    ): Any? {
        val resolved = redefinitionAwareReferenceResolver.resolveOrNull(instance, feature) as FeatureDeclaration?
        if (resolved?.expression == null) {
            return null
        }
        val evaluation = try {
            compileTimeExpressionEvaluatorProvider.getEvaluator(instance).evaluateElement(resolved)
        } catch (_: EvaluationFailureException) {
            return null
        }
        return when (evaluation) {
            is NothingEvaluation -> null
            is IntegerEvaluation -> {
                if (kind == PatternValueTypes.Kind.REAL) {
                    evaluation.value.toDouble()
                } else {
                    evaluation.value
                }
            }
            is RealEvaluation -> evaluation.value
            is BooleanEvaluation -> evaluation.value
            is StringEvaluation -> evaluation.value
            is EnumLiteralEvaluation -> evaluation.literal
            else -> sourceError(resolved, "Feature '${resolved.name}' holds no single value a pattern reads")
        }
    }

    private fun hasDomain(
        instance: Instance,
        domain: DomainDeclaration,
    ): Boolean {
        return instance.domain == domain || domain in inheritanceHandler.getTransitiveSuperDomains(instance.domain)
    }

    private fun matchesOf(
        cursor: Cursor<Tuple, Boolean>,
        instances: List<Instance>,
    ): List<PatternMatch> {
        val tuples = mutableListOf<Tuple>()
        while (cursor.move()) {
            tuples += cursor.key
        }
        return tuples.sorted().map { tuple ->
            PatternMatch(
                (0..<tuple.size).map {
                    instances[tuple.get(it)]
                },
            )
        }
    }

}
