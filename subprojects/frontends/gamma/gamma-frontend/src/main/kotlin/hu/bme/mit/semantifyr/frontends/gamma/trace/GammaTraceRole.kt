/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.trace

import hu.bme.mit.semantifyr.verifier.ReportAnnotation
import hu.bme.mit.semantifyr.verifier.ReportCall
import hu.bme.mit.semantifyr.verifier.ReportPropertyValue
import hu.bme.mit.semantifyr.verifier.ReportState
import hu.bme.mit.semantifyr.verifier.ReportTrace

enum class GammaTraceRole {
    ActiveState,
    VariableValue,
    StepEnd,
    StepDuration,
    TimeUnit,
    ReceivedEvent,
    RaisedEvent,
    FiredTransition,
    ;

    val annotationName: String
        get() {
            return "semantifyr::gamma::traces::$name"
        }
}

class GammaTraceRoles(
    private val trace: ReportTrace,
) {
    private val propertyRoles = trace.properties.associate {
        it.property to rolesOf(it.annotations)
    }

    private val transitionRoles = trace.transitions.associate {
        it.transition to rolesOf(it.annotations)
    }

    fun valuesOf(role: GammaTraceRole, state: ReportState): List<ReportPropertyValue> {
        return (trace.constants + state.properties).filter {
            role in propertyRoles.getValue(it.property)
        }
    }

    fun isAbsent(role: GammaTraceRole): Boolean {
        return trace.absent.any {
            role in propertyRoles.getValue(it.property)
        }
    }

    fun hasRole(call: ReportCall, role: GammaTraceRole): Boolean {
        return role in transitionRoles[call.transition].orEmpty()
    }

    private fun rolesOf(annotations: List<ReportAnnotation>): Set<GammaTraceRole> {
        val names = annotations.map {
            it.annotation
        }
        return GammaTraceRole.entries.filter {
            it.annotationName in names
        }.toSet()
    }
}
