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
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.NothingEvaluation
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
) {

    private val logger by loggerFactory()

    fun evaluate(
        instanceTree: InstanceTree,
        patterns: Collection<PatternDeclaration>,
    ): PatternEvaluation {
        val instances = instanceTree.rootInstance.treeSequence().toList()
        val symbols = InstanceModelSymbols()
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
                translator.translatedPatterns.mapValues { (_, query) ->
                    matchesOf(queryEngine.getResultSet(query).all, instances)
                }
            }
            logger.info { "Evaluated ${translator.translatedPatterns.size} pattern(s) over ${instances.size} instance(s) and ${symbols.elements.size} symbol(s): translation ${translationTime.inWholeMilliseconds} ms, store ${storeTime.inWholeMilliseconds} ms, model ${modelTime.inWholeMilliseconds} ms, export ${exportTime.inWholeMilliseconds} ms, matching ${matchTime.inWholeMilliseconds} ms" }
            return PatternEvaluation(matches)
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
        for (element in symbols.elements) {
            val interpretation = model.getInterpretation(symbols.viewOf(element).symbol)
            for (instance in instances) {
                val node = nodes.getValue(instance)
                when (element) {
                    is ClassDeclaration -> {
                        if (element in inheritanceHandler.getTransitiveSuperDomains(instance.domain)) {
                            interpretation.put(Tuple.of(node), true)
                        }
                    }
                    is FeatureDeclaration -> {
                        for (held in instancesAt(instance, element)) {
                            interpretation.put(Tuple.of(node, nodes.getValue(held)), true)
                        }
                    }
                }
            }
        }
    }

    private fun instancesAt(
        instance: Instance,
        feature: FeatureDeclaration,
    ): Set<Instance> {
        val declaringDomain = feature.eContainer() as DomainDeclaration
        if (!hasDomain(instance, declaringDomain)) {
            return emptySet()
        }
        val resolved = redefinitionAwareReferenceResolver.resolveOrNull(instance, feature) ?: return emptySet()
        return when (val evaluation = compileTimeExpressionEvaluatorProvider.getEvaluator(instance).evaluateElement(resolved)) {
            is InstanceEvaluation -> evaluation.instances
            is NothingEvaluation -> emptySet()
            else -> sourceError(resolved, "Feature '${resolved.name}' does not evaluate to instances")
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
