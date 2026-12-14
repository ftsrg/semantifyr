/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationRequest
import hu.bme.mit.semantifyr.compiler.pipeline.context.TransitionCallTraceMap
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.expression.evaluateTyped
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.copy
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.EcoreUtil2

sealed interface ArgumentTrace {
    val parameterDeclaration: ParameterDeclaration

    class Constant(
        override val parameterDeclaration: ParameterDeclaration,
        val evaluation: ExpressionEvaluation,
    ) : ArgumentTrace

    class Recorded(
        override val parameterDeclaration: ParameterDeclaration,
        val variable: VariableDeclaration,
    ) : ArgumentTrace
}

class TransitionCallTrace(
    val self: InstanceEvaluation,
    val transitionDeclaration: TransitionDeclaration,
    val arguments: List<ArgumentTrace>,
    val parent: TransitionCallTrace?,
) {
    val recordedArguments: List<ArgumentTrace.Recorded>
        get() = arguments.filterIsInstance<ArgumentTrace.Recorded>()
}

class TracedCall(
    val tracerAssignment: AssignmentOperation,
    val argumentRecords: List<AssignmentOperation>,
    val trace: TransitionCallTrace,
)

private fun classOrDatatypeOf(domain: DomainDeclaration?): DomainDeclaration? {
    if (domain is FeatureDeclaration) {
        return domain.typeSpecification.domain
    }
    return domain
}

@CompilationScoped
class TransitionCallTraceTransformer @Inject constructor(
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val builtinSymbolResolver: BuiltinSymbolResolver,
    request: CompilationRequest,
) {

    private val inlinedOxsts = request.inlinedOxsts

    private var tracerCount = 0

    fun traceTransitionCall(
        instance: Instance,
        containerInstance: Instance,
        transitionDeclaration: TransitionDeclaration,
        callExpression: CallSuffixExpression,
        runtimeArguments: Map<ParameterDeclaration, LocalVarDeclarationOperation>,
        parent: TransitionCallTrace?,
    ): TracedCall {
        val tracerIndex = tracerCount++
        val tracerVariable = createTracerVariable(tracerIndex, transitionDeclaration)

        val evaluator = compileTimeExpressionEvaluatorProvider.getEvaluator(instance)
        val argumentRecords = mutableListOf<AssignmentOperation>()
        val transitionCallTrace = TransitionCallTrace(
            self = InstanceEvaluation(containerInstance),
            transitionDeclaration = transitionDeclaration,
            arguments = transitionDeclaration.parameters.withIndex().mapNotNull { (index, parameter) ->
                val argument = OxstsUtils.getArgumentFor(callExpression.arguments, parameter, index)
                val temporary = runtimeArguments[parameter]
                if (argument != null && temporary != null) {
                    val variable = createArgumentVariable(tracerIndex, transitionDeclaration, parameter, argument.expression, temporary)
                    argumentRecords += OxstsFactory.createAssignmentOperation().also {
                        it.reference = OxstsFactory.createElementReference(variable)
                        it.expression = OxstsFactory.createElementReference(temporary)
                    }
                    return@mapNotNull ArgumentTrace.Recorded(parameter, variable)
                }
                argument?.let {
                    val evaluation = try {
                        evaluator.evaluateTyped(ExpressionEvaluation::class.java, it.expression)
                    } catch (_: EvaluationFailureException) {
                        sourceError(it.expression, "The argument of traced transition '${transitionDeclaration.name}' is not evaluable at compile time")
                    }
                    ArgumentTrace.Constant(parameter, evaluation)
                }
            },
            parent = parent,
        )
        inlinedOxsts.variables += tracerVariable
        inlinedOxsts.variables += transitionCallTrace.recordedArguments.map {
            it.variable
        }

        val tracerAssignment = createTracerAssignment(tracerVariable)
        return TracedCall(tracerAssignment, argumentRecords, transitionCallTrace)
    }

    fun resetTracers(tracedCalls: List<TracedCall>) {
        val callVariables = traceMapOf(tracedCalls, emptyList()).callVariables
        for (branch in inlinedOxsts.mainTransition.branches) {
            for (variable in callVariables.reversed()) {
                branch.steps.addFirst(createReset(variable))
            }
        }
    }

    fun removeUncalledTracers(tracedCalls: List<TracedCall>, propertyObservations: List<PropertyObservation>): TransitionCallTraceMap {
        val (calledTraces, uncalledTraces) = tracedCalls.partition {
            EcoreUtil.isAncestor(inlinedOxsts, it.tracerAssignment)
        }
        val uncalledVariables = traceMapOf(uncalledTraces, emptyList()).callVariables
        if (uncalledVariables.isNotEmpty()) {
            val resets = inlinedOxsts.eAllOfType<AssignmentOperation>().filter {
                (it.reference as? ElementReference)?.element in uncalledVariables
            }.toList()
            for (reset in resets) {
                EcoreUtil2.remove(reset)
            }
            inlinedOxsts.variables -= uncalledVariables
        }
        return traceMapOf(calledTraces, propertyObservations)
    }

    private fun traceMapOf(tracedCalls: List<TracedCall>, propertyObservations: List<PropertyObservation>): TransitionCallTraceMap {
        return TransitionCallTraceMap(
            tracedCalls.associate {
                it.tracerAssignment.assignedVariable to it.trace
            },
            propertyObservations,
        )
    }

    private fun createTracerVariable(tracerIndex: Int, context: EObject): VariableDeclaration {
        return createObservationVariable(
            name = TransitionTracerNames.tracerName(tracerIndex),
            typeSpecification = OxstsFactory.createTypeSpecification().also {
                it.domain = builtinSymbolResolver.boolDatatype(context)
            },
            initialValue = OxstsFactory.createLiteralBoolean(false),
            context = context,
        )
    }

    private fun createArgumentVariable(
        tracerIndex: Int,
        transitionDeclaration: TransitionDeclaration,
        parameter: ParameterDeclaration,
        argument: Expression,
        temporary: LocalVarDeclarationOperation,
    ): VariableDeclaration {
        // the local an argument is passed in has the parameter's type, or for an `any` parameter the argument's own
        val domain = temporary.typeSpecification.domain
        if (classOrDatatypeOf(domain) is RecordDeclaration) {
            sourceError(argument, "Record arguments of the traced transition '${transitionDeclaration.name}' are not yet supported by the compiler, the witness cannot record a record value.")
        }
        return createRecordingVariable(TransitionTracerNames.argumentName(tracerIndex, parameter.name), domain, parameter)
    }

    fun createRecordingVariable(
        name: String,
        recordedDomain: DomainDeclaration?,
        context: EObject,
    ): VariableDeclaration {
        val domain = classOrDatatypeOf(recordedDomain)
        val typeSpecification = OxstsFactory.createTypeSpecification().also {
            it.domain = domain
        }
        val initialValue = when {
            domain === builtinSymbolResolver.intDatatype(context) -> OxstsFactory.createLiteralInteger(0)
            domain === builtinSymbolResolver.boolDatatype(context) -> OxstsFactory.createLiteralBoolean(false)
            domain === builtinSymbolResolver.realDatatype(context) -> OxstsFactory.createLiteralReal().also {
                it.value = 0.0
            }
            domain === builtinSymbolResolver.stringDatatype(context) -> OxstsFactory.createLiteralString().also {
                it.value = ""
            }
            domain is EnumDeclaration -> OxstsFactory.createElementReference(domain.literals.first())
            domain is ClassDeclaration -> {
                typeSpecification.multiplicity = OxstsFactory.createDefiniteMultiplicity().also {
                    it.expression = OxstsFactory.createRangeExpression().also { range ->
                        range.left = OxstsFactory.createLiteralInteger(0)
                        range.right = OxstsFactory.createLiteralInteger(1)
                    }
                }
                OxstsFactory.createLiteralNothing()
            }
            domain === builtinSymbolResolver.anyDatatype(context) -> OxstsFactory.createLiteralInteger(0)
            else -> error("No recording variable for a run-time value of type '${domain?.name}'")
        }
        return createObservationVariable(
            name = name,
            typeSpecification = typeSpecification,
            initialValue = initialValue,
            context = context,
        )
    }

    private fun createObservationVariable(
        name: String,
        typeSpecification: TypeSpecification,
        initialValue: Expression,
        context: EObject,
    ): VariableDeclaration {
        return OxstsFactory.createVariableDeclaration().also {
            it.name = name
            it.typeSpecification = typeSpecification
            it.expression = initialValue
            it.annotation = OxstsFactory.createAnnotationContainer().also {
                it.annotations += OxstsFactory.createAnnotation().also {
                    it.declaration = builtinSymbolResolver.nonOptimizableAnnotation(context)
                }
            }
        }
    }

    private fun createReset(variable: VariableDeclaration): AssignmentOperation {
        return OxstsFactory.createAssignmentOperation().also {
            it.reference = OxstsFactory.createElementReference(variable)
            it.expression = variable.expression.copy()
        }
    }

    private fun createTracerAssignment(variable: VariableDeclaration): AssignmentOperation {
        return OxstsFactory.createAssignmentOperation().also {
            it.reference = OxstsFactory.createElementReference(variable)
            it.expression = OxstsFactory.createLiteralBoolean(true)
        }
    }

    private val AssignmentOperation.assignedVariable: VariableDeclaration
        get() = (reference as ElementReference).element as VariableDeclaration

}
