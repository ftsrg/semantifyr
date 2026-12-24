/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier

import hu.bme.mit.semantifyr.backend.witness.Fraction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class ReportTypeKind {
    @SerialName("datatype")
    Datatype,

    @SerialName("enum")
    Enum,

    @SerialName("class")
    Class,

    @SerialName("record")
    Record,

    @SerialName("feature")
    Feature,
}

@Serializable
data class ReportType(
    val kind: ReportTypeKind,
    val name: String,
)

@Serializable
data class ObservedParameter(
    val parameter: String,
    val type: ReportType,
)

@Serializable
data class ReportAnnotation(
    val annotation: String,
    val arguments: Map<String, ReportValue>,
)

@Serializable
data class ObservedTransition(
    val transition: String,
    val parameters: List<ObservedParameter>,
    val annotations: List<ReportAnnotation> = emptyList(),
)

@Serializable
data class ObservedProperty(
    val property: String,
    val type: ReportType,
    val annotations: List<ReportAnnotation>,
)

@Serializable
data class ReportPropertyValue(
    val self: String,
    val property: String,
    val value: ReportValue,
)

@Serializable
data class ObservedSlot(
    val array: String,
    val index: Int,
    val size: Int,
)

@Serializable
data class ObservedVariable(
    val variable: String,
    val type: ReportType,
    val slot: ObservedSlot? = null,
)

@Serializable
data class ReportCall(
    val self: String,
    val transition: String,
    val arguments: Map<String, ReportValue>,
    val calls: List<ReportCall>,
)

@Serializable
data class ReportInitialEntry(
    val state: Int,
    val calls: List<ReportCall>,
)

@Serializable
data class ReportObservation(
    val self: String,
    val property: String,
)

@Serializable
data class ReportState(
    val values: Map<String, ReportValue>,
    val properties: List<ReportPropertyValue> = emptyList(),
)

@Serializable
data class ReportStep(
    val source: Int,
    val target: Int,
    @Serializable(with = FractionSerializer::class)
    val elapsed: Fraction,
    val calls: List<ReportCall>,
)

@Serializable
data class ReportTrace(
    val transitions: List<ObservedTransition>,
    val variables: List<ObservedVariable>,
    val initial: ReportInitialEntry,
    val states: List<ReportState>,
    val steps: List<ReportStep>,
    val properties: List<ObservedProperty> = emptyList(),
    val constants: List<ReportPropertyValue> = emptyList(),
    val absent: List<ReportObservation> = emptyList(),
) {
    init {
        require(initial.state in states.indices) {
            "the initial entry names the state ${initial.state}, which the trace does not hold"
        }
        for (step in steps) {
            require(step.source in states.indices && step.target in states.indices) {
                "a step goes from the state ${step.source} to ${step.target}, which the trace does not hold"
            }
        }
        val declared = variables.map {
            it.variable
        }.toSet()
        for (state in states) {
            for ((key, value) in state.values) {
                require(key in declared) {
                    "a state holds $key, which the trace does not list among its variables"
                }
                require(value !is ReportValue.Array) {
                    "a state holds the array $key whole instead of slot by slot"
                }
            }
        }
        checkObservations()
    }

    private fun checkObservations() {
        val stateObservations = states.map {
            observationsOf(it.properties)
        }.distinct()
        require(stateObservations.size <= 1) {
            "the states of the trace report different observed properties"
        }
        val observations = observationsOf(constants) + stateObservations.flatten() + absent
        val declared = properties.map {
            it.property
        }.toSet()
        for (observation in observations) {
            require(observation.property in declared) {
                "the trace reports ${observation.property} on ${observation.self}, which it does not list among its properties"
            }
        }
        require(observations.distinct().size == observations.size) {
            "the trace reports an observed property in more than one of its constants, its states, and its absent properties"
        }
    }

    private fun observationsOf(values: List<ReportPropertyValue>): List<ReportObservation> {
        return values.map {
            ReportObservation(it.self, it.property)
        }
    }
}
