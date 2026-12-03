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
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.NothingEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import org.eclipse.xtext.EcoreUtil2
import tools.refinery.store.map.Cursor
import tools.refinery.store.model.Model
import tools.refinery.store.model.ModelStore
import tools.refinery.store.query.ModelQueryAdapter
import tools.refinery.store.query.interpreter.QueryInterpreterAdapter
import tools.refinery.store.tuple.Tuple
import kotlin.time.measureTime
import kotlin.time.measureTimedValue

class PatternMatcher @Inject constructor(
    private val inheritanceHandler: InheritanceHandler,
    private val redefinitionAwareReferenceResolver: RedefinitionAwareReferenceResolver,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val patternTypes: PatternTypes,
    private val patternClauses: PatternClauses,
) {

    data class Request(
        val definition: PatternDefinition,
        val inputs: Map<String, Any>,
    )

    // tree order numbers the nodes, and the node numbers order the matches
    internal class Nodes(rootInstance: Instance) {

        private val idsByInstance = LinkedHashMap<Instance, Int>()

        private val instancesById = HashMap<Int, Instance>()

        init {
            for (instance in rootInstance.treeSequence()) {
                val id = idsByInstance.size
                idsByInstance[instance] = id
                instancesById[id] = instance
            }
        }

        val universe: Instance = rootInstance

        val instances: Set<Instance>
            get() = idsByInstance.keys

        fun idOf(instance: Instance): Int {
            return idsByInstance.getValue(instance)
        }

        fun instancesOf(tuple: Tuple): List<Instance> {
            return (0..<tuple.size).map {
                instancesById.getValue(tuple.get(it))
            }
        }

    }

    private class ResultEntry<V>(
        val tuple: Tuple,
        val value: V,
    )

    private val logger by loggerFactory()

    // one store and one model answer every request of a compilation: a new input tuple is a change the engine absorbs
    inner class Session internal constructor(
        private val nodes: Nodes,
        private val translator: PatternTranslator,
        private val enumerations: Map<PatternDefinition, PatternTranslator.Enumeration>,
        private val model: Model,
    ) {

        private val queryEngine = model.getAdapter(ModelQueryAdapter::class.java)

        private var nextRequestNode = nodes.instances.size

        fun matches(requests: Collection<Request>): Map<Request, List<PatternMatch>> {
            val placed = requests.associateWith {
                place(it)
            }
            queryEngine.flushChanges()
            val reachable = reachableFrom(
                requests.map {
                    it.definition
                },
            )
            val division = translator.divisionChecks.firstOrNull {
                PatternClauses.definitionOf(it.division) in reachable && queryEngine.getResultSet(it.query).all.move()
            }?.division
            if (division != null) {
                val divider = PatternClauses.definitionOf(division) as NamedElement
                sourceError(division, "Pattern '${divider.name}' divides by zero")
            }
            return placed.mapValues { (request, requestNode) ->
                matchesOf(queryEngine, enumerationOf(request.definition), nodes, requestNode)
            }
        }

        private fun enumerationOf(definition: PatternDefinition): PatternTranslator.Enumeration {
            return checkNotNull(enumerations[definition]) {
                "Pattern '${(definition as NamedElement).name}' is read, but the store of the compilation was built without it"
            }
        }

        private fun place(request: Request): Int? {
            val symbols = enumerationOf(request.definition).request ?: return null
            val requestNode = nextRequestNode++
            model.getInterpretation(symbols.request.symbol).put(Tuple.of(requestNode), true)
            for ((name, view) in symbols.inputs) {
                model.getInterpretation(view.symbol).put(Tuple.of(requestNode), request.inputs.getValue(name))
            }
            return requestNode
        }

    }

    fun open(
        instanceTree: InstanceTree,
        definitions: Collection<PatternDefinition>,
    ): Session {
        val nodes = Nodes(instanceTree.rootInstance)
        val symbols = InstanceModelSymbols(patternTypes)
        val translator = PatternTranslator(symbols, patternTypes, patternClauses)
        val (enumerations, translationTime) = measureTimedValue {
            definitions.associateWith {
                translator.enumerate(it)
            }
        }
        val (store, storeTime) = measureTimedValue {
            ModelStore.builder()
                .symbols(symbols.symbols + translator.requestSymbols)
                .with(QueryInterpreterAdapter.builder().queries(translator.queries))
                .build()
        }
        val model = store.createEmptyModel()
        val exportTime = measureTime {
            export(model, symbols, nodes)
        }
        logger.info { "Built the pattern store of ${definitions.size} pattern(s) over ${nodes.instances.size} instance(s) and ${symbols.symbols.size} symbol(s): translation ${translationTime.inWholeMilliseconds} ms, store ${storeTime.inWholeMilliseconds} ms, export ${exportTime.inWholeMilliseconds} ms" }
        return Session(nodes, translator, enumerations, model)
    }

    private fun reachableFrom(definitions: Collection<PatternDefinition>): Set<PatternDefinition> {
        val reached = LinkedHashSet<PatternDefinition>()
        val queue = ArrayDeque(definitions)
        while (queue.any()) {
            val definition = queue.removeFirst()
            if (!reached.add(definition)) {
                continue
            }
            for (atom in EcoreUtil2.getAllContentsOfType(definition, PatternAtom::class.java)) {
                val called = atom.symbol
                if (called is PatternDefinition) {
                    queue += called
                }
            }
        }
        return reached
    }

    private fun export(
        model: Model,
        symbols: InstanceModelSymbols,
        nodes: Nodes,
    ) {
        for (element in symbols.relationElements) {
            val interpretation = model.getInterpretation(symbols.relationViewOf(element).symbol)
            when (element) {
                is ClassDeclaration -> {
                    for (instance in nodes.instances) {
                        if (hasDomain(instance, element)) {
                            interpretation.put(Tuple.of(nodes.idOf(instance)), true)
                        }
                    }
                }
                is FeatureDeclaration -> {
                    for (holder in holdersOf(element, nodes)) {
                        for (held in instancesAt(holder, element)) {
                            interpretation.put(keyOf(element, holder, nodes, nodes.idOf(held)), true)
                        }
                    }
                }
            }
        }
        for (valueSymbol in symbols.valueSymbols) {
            val interpretation = model.getInterpretation(valueSymbol.symbol)
            for (holder in holdersOf(valueSymbol.feature, nodes)) {
                val value = valueAt(holder, valueSymbol.feature)
                if (value != null && PatternValues.kindOf(value) == valueSymbol.kind) {
                    interpretation.put(keyOf(valueSymbol.feature, holder, nodes), value)
                }
            }
        }
    }

    // a global feature's holder is the universe, which its key leaves out
    private fun keyOf(
        feature: FeatureDeclaration,
        holder: Instance,
        nodes: Nodes,
        vararg held: Int,
    ): Tuple {
        if (patternTypes.isGlobal(feature)) {
            return Tuple.of(*held)
        }
        return Tuple.of(nodes.idOf(holder), *held)
    }

    private fun holdersOf(
        feature: FeatureDeclaration,
        nodes: Nodes,
    ): List<Instance> {
        if (patternTypes.isGlobal(feature)) {
            return listOf(nodes.universe)
        }
        val declaringDomain = feature.eContainer() as DomainDeclaration
        return nodes.instances.filter {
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

    // an unbound feature, or one bound to no compile-time constant, holds no value
    private fun valueAt(
        instance: Instance,
        feature: FeatureDeclaration,
    ): Any? {
        val resolved = redefinitionAwareReferenceResolver.resolveOrNull(instance, feature) as FeatureDeclaration?
        if (resolved?.expression == null) {
            return null
        }
        val declared = patternTypes.valueTypeOrNull(feature)?.kind()
        return try {
            val evaluation = compileTimeExpressionEvaluatorProvider.getEvaluator(instance).evaluateElement(resolved)
            PatternValues.valueOrNull(evaluation, declared, resolved)
        } catch (_: EvaluationFailureException) {
            null
        }
    }

    private fun matchesOf(
        queryEngine: ModelQueryAdapter,
        enumeration: PatternTranslator.Enumeration,
        nodes: Nodes,
        requestNode: Int?,
    ): List<PatternMatch> {
        val nodeQuery = enumeration.nodeQuery
        if (nodeQuery != null) {
            return entriesOf(queryEngine.getResultSet(nodeQuery).all, requestNode).map {
                PatternMatch(nodes.instancesOf(it.tuple))
            }
        }
        return entriesOf(queryEngine.getResultSet(enumeration.rowQuery!!).all, requestNode).flatMap { entry ->
            val instances = nodes.instancesOf(entry.tuple)
            entry.value.rows.map {
                PatternMatch(interleave(enumeration.parameters, instances, it.values))
            }
        }
    }

    private fun interleave(
        parameters: List<PatternTypes.Parameter>,
        instances: List<Instance>,
        values: List<Any>,
    ): List<Any> {
        val instanceArguments = instances.iterator()
        val valueArguments = values.iterator()
        return parameters.map {
            if (it.type().isNode) {
                instanceArguments.next()
            } else {
                valueArguments.next()
            }
        }
    }

    // a request's matches lead with its node, which the match leaves out
    private fun <V> entriesOf(
        cursor: Cursor<Tuple, V>,
        requestNode: Int?,
    ): List<ResultEntry<V>> {
        val entries = mutableListOf<ResultEntry<V>>()
        while (cursor.move()) {
            val key = cursor.key
            if (requestNode == null) {
                entries += ResultEntry(key, cursor.value)
            } else if (key.get(0) == requestNode) {
                val rest = IntArray(key.size - 1) {
                    key.get(it + 1)
                }
                entries += ResultEntry(Tuple.of(*rest), cursor.value)
            }
        }
        return entries.sortedWith { left, right ->
            left.tuple.compareTo(right.tuple)
        }
    }

}
