/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import tools.refinery.logic.dnf.Query
import tools.refinery.store.query.resultset.OrderedResultSetImpl
import tools.refinery.store.representation.AnySymbol
import tools.refinery.store.representation.Symbol
import tools.refinery.store.tuple.Tuple

class CompiledPattern(
    val query: Query<*>,
    val selfSymbol: Symbol<Boolean>?,
    val inputSymbols: Map<NamedElement, Symbol<Any>>,
    val parameters: List<PatternTypeResolver.Parameter>,
) {

    val requestSymbols: List<AnySymbol> = listOfNotNull(selfSymbol) + inputSymbols.values

    fun matchesOf(
        model: RefineryModel,
        self: Instance,
        inputs: Map<NamedElement, Any>,
    ): List<PatternMatch> {
        placeRequest(model, self, inputs)
        model.queryEngine.flushChanges()
        val matches = readMatches(model, self, inputs)
        clearRequest(model, self)
        return matches
    }

    private fun placeRequest(
        model: RefineryModel,
        self: Instance,
        inputs: Map<NamedElement, Any>,
    ) {
        selfSymbol?.let {
            model.model.getInterpretation(it).put(Tuple.of(model.requestNode, model.nodeOf(self)), true)
        }
        for ((parameter, symbol) in inputSymbols) {
            model.model.getInterpretation(symbol).put(Tuple.of(model.requestNode), inputs.getValue(parameter))
        }
    }

    private fun clearRequest(
        model: RefineryModel,
        self: Instance,
    ) {
        selfSymbol?.let {
            model.model.getInterpretation(it).put(Tuple.of(model.requestNode, model.nodeOf(self)), false)
        }
        for (symbol in inputSymbols.values) {
            model.model.getInterpretation(symbol).put(Tuple.of(model.requestNode), null)
        }
    }

    private fun readMatches(
        model: RefineryModel,
        self: Instance,
        inputs: Map<NamedElement, Any>,
    ): List<PatternMatch> {
        val firstNodeColumn = if (requestSymbols.isEmpty()) {
            0
        } else {
            1
        }
        return OrderedResultSetImpl(model.queryEngine.getResultSet(query)).use { resultSet ->
            (0 until resultSet.size()).flatMap { index ->
                val key = resultSet.getKey(index)
                val nodes = (firstNodeColumn until key.size).map {
                    model.instanceOf(key.get(it))
                }
                val rows = when (val value = resultSet.get(key)) {
                    is DataRowSet -> value.rows.map {
                        it.values
                    }
                    else -> listOf(emptyList())
                }
                rows.map {
                    PatternMatch(argumentsOf(self, nodes, it, inputs))
                }
            }
        }
    }

    private fun argumentsOf(
        self: Instance,
        nodes: List<Instance>,
        values: List<Any>,
        inputs: Map<NamedElement, Any>,
    ): List<Any> {
        val nextNode = nodes.iterator()
        val nextValue = values.iterator()
        return parameters.mapIndexed { index, parameter ->
            when {
                index == 0 && selfSymbol != null -> self
                parameter.variable() in inputSymbols -> inputs.getValue(parameter.variable())
                parameter.type().isNode -> nextNode.next()
                else -> nextValue.next()
            }
        }
    }

}
