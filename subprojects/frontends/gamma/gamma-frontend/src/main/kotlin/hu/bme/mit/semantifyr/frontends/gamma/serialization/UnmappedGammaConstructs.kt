/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.serialization

import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ArithmeticUnaryOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ClockDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ControlFunction
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ControlSpecification
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventParameterReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Expression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.FieldAssignment
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.FiredTransitionExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaUtils
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.InstanceElementExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.MessageQueue
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RecordLiteralExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RecordType
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.SetTimeoutAction
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.StatechartDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TimeSpecification
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TypeDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VariableDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.nodemodel.util.NodeModelUtils

class UnmappedGammaConstruct(
    val element: EObject,
    val construct: String,
    val reason: String = "is not mapped to the Semantifyr Language yet",
) {
    val location: String
        get() {
            val file = element.eResource()?.uri?.lastSegment() ?: "<unknown>"
            val line = NodeModelUtils.getNode(element)?.startLine ?: 0
            return "$file:$line"
        }

    override fun toString(): String {
        return "$location: $construct $reason"
    }
}

class UnmappedGammaConstructException(
    val constructs: List<UnmappedGammaConstruct>,
) : RuntimeException(constructs.joinToString("\n"))

object UnmappedGammaConstructs {

    fun check(gammaPackage: GammaModelPackage) {
        val constructs = collect(gammaPackage)
        if (constructs.isNotEmpty()) {
            throw UnmappedGammaConstructException(constructs)
        }
    }

    fun collect(gammaPackage: GammaModelPackage): List<UnmappedGammaConstruct> {
        return EcoreUtil2.eAllContentsAsList(gammaPackage).mapNotNull {
            describe(it)
        }
    }

    private fun describe(element: EObject): UnmappedGammaConstruct? {
        val construct = when (element) {
            is RecordType -> {
                if (element.eContainer() !is TypeDeclaration) {
                    "an anonymous record type"
                } else {
                    null
                }
            }
            is VariableDeclaration -> {
                describe(element)
            }
            is RecordLiteralExpression -> {
                if (!isInitialValue(element)) {
                    "a record literal outside a variable's initial value"
                } else {
                    null
                }
            }
            is EventParameterReferenceExpression -> {
                if (isInVerificationCase(element)) {
                    "the event parameter reference '${element.parameter?.name}' in a property"
                } else {
                    null
                }
            }
            is FiredTransitionExpression -> {
                "a fired transition in a property"
            }
            is ControlSpecification -> {
                return describe(element)
            }
            is MessageQueue -> {
                describe(element)
            }
            is ClockDeclaration -> {
                if (GammaUtils.evaluateInteger(element.value) == null) {
                    "the rate of clock '${element.name}' other than a constant"
                } else {
                    null
                }
            }
            is SetTimeoutAction -> {
                if (GammaUtils.evaluateInteger(element.value) == null) {
                    "the value of timeout '${element.timeout?.name}' other than a constant"
                } else {
                    null
                }
            }
            is TimeSpecification -> {
                if (GammaUtils.evaluateInteger(element.value) == null) {
                    "an orchestrating period other than a constant"
                } else {
                    null
                }
            }
            is StatechartDeclaration -> {
                describeAsynchronous(element)
            }
            is InstanceElementExpression -> {
                if (!isInVerificationCase(element)) {
                    "a component instance reference in a statechart"
                } else {
                    null
                }
            }
            else -> {
                null
            }
        }
        return construct?.let {
            UnmappedGammaConstruct(element, it)
        }
    }

    private fun describe(specification: ControlSpecification): UnmappedGammaConstruct? {
        return when (specification.controlFunction) {
            ControlFunction.RUN_TO_COMPLETION -> UnmappedGammaConstruct(specification, "the full-step control function", "is refused")
            else -> null
        }
    }

    private fun describe(queue: MessageQueue): String? {
        if (GammaUtils.evaluateInteger(queue.capacity) == null) {
            return "the capacity of queue '${queue.name}' other than a constant"
        }
        return null
    }

    private fun describeAsynchronous(statechart: StatechartDeclaration): String? {
        if (!statechart.isAsynchronous) {
            return null
        }
        if (statechart.capacity != null && GammaUtils.evaluateInteger(statechart.capacity) == null) {
            return "the capacity of statechart '${statechart.name}' other than a constant"
        }
        return null
    }

    private fun isInVerificationCase(element: EObject): Boolean {
        return EcoreUtil2.getContainerOfType(element, VerificationCaseDeclaration::class.java) != null
    }

    private fun isInitialValue(literal: RecordLiteralExpression): Boolean {
        var current: EObject = literal
        while (current.eContainer() is FieldAssignment) {
            current = current.eContainer().eContainer()
        }
        return current.eContainingFeature() == GammaPackage.Literals.VARIABLE_DECLARATION__DEFAULT
    }

    private fun describe(variable: VariableDeclaration): String? {
        val default = variable.default ?: return null
        val recordType = GammaUtils.resolveType(variable.type) as? RecordType
        if (recordType == null) {
            if (!isLiteral(default)) {
                return "the non-literal initial value of variable '${variable.name}'"
            }
            return null
        }
        if (default !is RecordLiteralExpression || GammaUtils.resolveType(default.typeDeclaration.type) != recordType || !hasLiteralLeaves(default)) {
            return "the initial value of record variable '${variable.name}' other than a record literal of literals"
        }
        return null
    }

    private fun isLiteral(expression: Expression): Boolean {
        return expression is LiteralExpression || (expression is ArithmeticUnaryOperator && expression.body is LiteralExpression)
    }

    private fun hasLiteralLeaves(literal: RecordLiteralExpression): Boolean {
        return literal.fieldAssignments.all {
            val value = it.value
            if (value is RecordLiteralExpression) {
                hasLiteralLeaves(value)
            } else {
                isLiteral(value)
            }
        }
    }
}
