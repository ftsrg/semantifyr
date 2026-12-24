/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.context

import hu.bme.mit.semantifyr.compiler.pipeline.inlining.ArgumentTrace
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.PropertyObservation
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.TransitionCallTrace
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

class TraceMap(
    private val traceMap: Map<VariableDeclaration, TransitionCallTrace>,
    val propertyObservations: List<PropertyObservation> = emptyList(),
) {

    val tracerVariables: Set<VariableDeclaration>
        get() = traceMap.keys

    val recordedProperties = propertyObservations.filterIsInstance<PropertyObservation.Recorded>()

    val argumentVariables = traceMap.values.flatMap { trace ->
        trace.recordedArguments.map {
            it.variable
        }
    }.toSet()

    val callVariables = traceMap.flatMap { (tracer, trace) ->
        listOf(tracer) + trace.recordedArguments.map {
            it.variable
        }
    }.toSet()

    val propertyVariables = recordedProperties.map {
        it.variable
    }.toSet()

    val recordedVariables = argumentVariables + propertyVariables

    val observedVariables = callVariables + propertyVariables

    fun copied(observations: List<PropertyObservation.Recorded>, copyOf: (VariableDeclaration) -> VariableDeclaration): TraceMap {
        val copiedTraces = traceMap.map { (tracer, trace) ->
            copyOf(tracer) to TransitionCallTrace(
                trace.self,
                trace.transitionDeclaration,
                trace.arguments.map {
                    when (it) {
                        is ArgumentTrace.Constant -> it
                        is ArgumentTrace.Recorded -> ArgumentTrace.Recorded(it.parameterDeclaration, copyOf(it.variable))
                    }
                },
                trace.parent,
            )
        }.toMap()
        return TraceMap(
            copiedTraces,
            observations.map {
                PropertyObservation.Recorded(it.instance, it.propertyDeclaration, copyOf(it.variable))
            },
        )
    }

    fun getTransitionCallTrace(variable: VariableDeclaration): TransitionCallTrace {
        return traceMap[variable] ?: error("No transition call trace was found for '${variable.name}'")
    }

}

class InstanceIdMapping(
    private val instanceToId: Map<Instance, Int>,
    private val idToInstance: Map<Int, Instance>,
) {

    val entries: Set<Map.Entry<Instance, Int>>
        get() = instanceToId.entries

    fun instanceOfId(id: Int): Instance {
        return idToInstance[id] ?: error("Unknown instance id: $id")
    }

}
