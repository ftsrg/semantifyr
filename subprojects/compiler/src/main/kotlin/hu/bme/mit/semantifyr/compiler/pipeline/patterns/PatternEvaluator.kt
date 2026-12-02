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
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauses
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.Kind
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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import tools.refinery.store.map.Cursor
import tools.refinery.store.model.Model
import tools.refinery.store.model.ModelStore
import tools.refinery.store.query.ModelQueryAdapter
import tools.refinery.store.query.interpreter.QueryInterpreterAdapter
import tools.refinery.store.tuple.Tuple
import java.math.BigInteger
import kotlin.time.measureTime
import kotlin.time.measureTimedValue

class PatternEvaluator @Inject constructor(
    private val inheritanceHandler: InheritanceHandler,
    private val redefinitionAwareReferenceResolver: RedefinitionAwareReferenceResolver,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val patternTypes: PatternTypes,
    private val patternClauses: PatternClauses,
) {

    class Result(
        val evaluation: PatternEvaluation,
        val divisionsByZero: List<PatternArithmetic>,
    )

    private class ExportedValue(
        val kind: Kind,
        val value: Any,
    )

    private class ResultEntry<V>(
        val tuple: Tuple,
        val value: V,
    )

    private val logger by loggerFactory()

    // the inputs, if any, are those of a called pattern, given to every definition
    fun evaluate(
        instanceTree: InstanceTree,
        definitions: Collection<PatternDefinition>,
        inputs: Map<String, Any> = emptyMap(),
    ): Result {
        val instances = instanceTree.rootInstance.treeSequence().toList()
        val symbols = InstanceModelSymbols(patternTypes)
        val translator = PatternTranslator(symbols, patternTypes, patternClauses)
        val (enumerations, translationTime) = measureTimedValue {
            definitions.associateWith {
                translator.enumerate(it, inputs)
            }
        }
        val queries = translator.queries
        val (store, storeTime) = measureTimedValue {
            ModelStore.builder()
                .symbols(symbols.symbols)
                .with(QueryInterpreterAdapter.builder().queries(queries))
                .build()
        }
        val (model, modelTime) = measureTimedValue {
            store.createEmptyModel()
        }
        model.use {
            val exportTime = measureTime {
                export(model, symbols, instances)
            }
            val (result, matchTime) = measureTimedValue {
                val queryEngine = model.getAdapter(ModelQueryAdapter::class.java)
                queryEngine.flushChanges()
                val matches = enumerations.mapValues { (_, enumeration) ->
                    matchesOf(queryEngine, enumeration, instances)
                }
                val divisionsByZero = translator.divisionChecks.filter {
                    queryEngine.getResultSet(it.query).all.move()
                }.map {
                    it.division
                }
                Result(PatternEvaluation(matches), divisionsByZero)
            }
            logger.info { "Evaluated ${definitions.size} pattern(s) over ${instances.size} instance(s) and ${symbols.symbols.size} symbol(s): translation ${translationTime.inWholeMilliseconds} ms, store ${storeTime.inWholeMilliseconds} ms, model ${modelTime.inWholeMilliseconds} ms, export ${exportTime.inWholeMilliseconds} ms, matching ${matchTime.inWholeMilliseconds} ms" }
            return result
        }
    }

    // an instance is a node numbered in the tree's order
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
                        if (hasDomain(instance, element)) {
                            interpretation.put(Tuple.of(nodes.getValue(instance)), true)
                        }
                    }
                }
                is FeatureDeclaration -> {
                    if (patternTypes.isGlobal(element)) {
                        for (held in instancesAt(universe, element)) {
                            interpretation.put(Tuple.of(nodes.getValue(held)), true)
                        }
                    } else {
                        for (holder in holdersOf(element, instances)) {
                            for (held in instancesAt(holder, element)) {
                                interpretation.put(Tuple.of(nodes.getValue(holder), nodes.getValue(held)), true)
                            }
                        }
                    }
                }
            }
        }
        for (valueSymbol in symbols.valueSymbols) {
            val feature = valueSymbol.feature
            val interpretation = model.getInterpretation(valueSymbol.symbol)
            val holders = if (patternTypes.isGlobal(feature)) {
                listOf(universe)
            } else {
                holdersOf(feature, instances)
            }
            for (holder in holders) {
                val exported = valueAt(holder, feature)
                if (exported != null && exported.kind == valueSymbol.kind) {
                    val key = if (patternTypes.isGlobal(feature)) {
                        Tuple.of()
                    } else {
                        Tuple.of(nodes.getValue(holder))
                    }
                    interpretation.put(key, exported.value)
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

    private fun hasDomain(
        instance: Instance,
        domain: DomainDeclaration,
    ): Boolean {
        return instance.domain == domain || domain in inheritanceHandler.getTransitiveSuperDomains(instance.domain)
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

    // a value is absent where the feature is unbound, bound to nothing, or bound to no compile-time constant; an int is a real where the feature is
    private fun valueAt(
        instance: Instance,
        feature: FeatureDeclaration,
    ): ExportedValue? {
        val resolved = redefinitionAwareReferenceResolver.resolveOrNull(instance, feature) as FeatureDeclaration?
        if (resolved?.expression == null) {
            return null
        }
        val evaluation = try {
            compileTimeExpressionEvaluatorProvider.getEvaluator(instance).evaluateElement(resolved)
        } catch (_: EvaluationFailureException) {
            return null
        }
        val declared = patternTypes.valueTypeOrNull(feature)?.kind()
        return when (evaluation) {
            is NothingEvaluation -> null
            is IntegerEvaluation -> {
                if (declared == Kind.REAL) {
                    ExportedValue(Kind.REAL, evaluation.value.toDouble())
                } else {
                    ExportedValue(Kind.INT, BigInteger.valueOf(evaluation.value.toLong()))
                }
            }
            is RealEvaluation -> ExportedValue(Kind.REAL, evaluation.value)
            is BooleanEvaluation -> ExportedValue(Kind.BOOL, evaluation.value)
            is StringEvaluation -> ExportedValue(Kind.STRING, evaluation.value)
            is EnumLiteralEvaluation -> ExportedValue(Kind.ENUM, evaluation.literal)
            else -> sourceError(resolved, "Feature '${resolved.name}' holds no single value a pattern reads")
        }
    }

    private fun matchesOf(
        queryEngine: ModelQueryAdapter,
        enumeration: PatternTranslator.Enumeration,
        instances: List<Instance>,
    ): List<PatternMatch> {
        val nodeQuery = enumeration.nodeQuery
        if (nodeQuery != null) {
            return entriesOf(queryEngine.getResultSet(nodeQuery).all).map {
                PatternMatch(nodesOf(it.tuple, instances))
            }
        }
        val matches = mutableListOf<PatternMatch>()
        for (entry in entriesOf(queryEngine.getResultSet(enumeration.rowQuery!!).all)) {
            val nodes = nodesOf(entry.tuple, instances)
            for (row in entry.value.rows) {
                val nodeValues = nodes.iterator()
                val dataValues = row.values.iterator()
                matches += PatternMatch(
                    enumeration.parameters.map {
                        if (it.type().isNode) {
                            nodeValues.next()
                        } else {
                            dataValues.next()
                        }
                    },
                )
            }
        }
        return matches
    }

    private fun nodesOf(
        tuple: Tuple,
        instances: List<Instance>,
    ): List<Instance> {
        return (0..<tuple.size).map {
            instances[tuple.get(it)]
        }
    }

    // in the tree's order, which `inline for` follows
    private fun <V> entriesOf(cursor: Cursor<Tuple, V>): List<ResultEntry<V>> {
        val entries = mutableListOf<ResultEntry<V>>()
        while (cursor.move()) {
            entries += ResultEntry(cursor.key, cursor.value)
        }
        return entries.sortedWith { left, right ->
            left.tuple.compareTo(right.tuple)
        }
    }

}
