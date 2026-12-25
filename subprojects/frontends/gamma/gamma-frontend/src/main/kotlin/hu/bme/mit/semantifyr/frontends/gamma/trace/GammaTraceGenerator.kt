/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.trace

import com.google.inject.Inject
import com.google.inject.Provider
import hu.bme.mit.semantifyr.backend.witness.Fraction
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceNames
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Act
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.AsynchronousAdapterDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.BooleanType
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComparisonOp
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComponentInstance
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComponentInstanceReference
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.CompositeComponentDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ExecutionTrace
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Expression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaFactory
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaUtils
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.PortDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Region
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.State
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Step
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Transition
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.UnaryOp
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VariableDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.serialization.GammaNameMap
import hu.bme.mit.semantifyr.verifier.ReportCall
import hu.bme.mit.semantifyr.verifier.ReportPropertyValue
import hu.bme.mit.semantifyr.verifier.ReportState
import hu.bme.mit.semantifyr.verifier.ReportStep
import hu.bme.mit.semantifyr.verifier.ReportTrace
import hu.bme.mit.semantifyr.verifier.ReportValue
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.resource.IResourceDescription
import org.eclipse.xtext.resource.IResourceFactory
import org.eclipse.xtext.resource.SaveOptions
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.resource.impl.ResourceDescriptionsData
import org.eclipse.xtext.serializer.ISerializer
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

class GammaTraceException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class GammaTraceGenerator @Inject constructor(
    private val resourceSetProvider: Provider<XtextResourceSet>,
    private val resourceFactory: IResourceFactory,
    private val resourceDescriptionManager: IResourceDescription.Manager,
    private val serializer: ISerializer,
) {

    private val factory = GammaFactory.eINSTANCE

    fun generate(
        verificationCase: VerificationCaseDeclaration,
        trace: ReportTrace,
        nameMap: GammaNameMap,
    ): ExecutionTrace {
        val roles = GammaTraceRoles(trace)
        val paths = InstancePaths(verificationCase, nameMap)

        val executionTrace = factory.createExecutionTrace().also {
            it.imports += factory.createImportStatement().also { importStatement ->
                importStatement.importedPackage = verificationCase.eContainer() as GammaModelPackage
            }
            it.name = "${verificationCase.name}Trace"
            it.verificationCase = verificationCase
            it.steps += createInitializationStep(trace, roles, paths)
            for (steps in stepsOfTheComponent(trace, roles)) {
                it.steps += createStep(trace, steps, roles, paths)
            }
        }

        addToResource(executionTrace, verificationCase)
        return executionTrace
    }

    fun serialize(executionTrace: ExecutionTrace): String {
        try {
            return serializer.serialize(executionTrace, SaveOptions.newBuilder().format().options)
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: RuntimeException) {
            // Xtext throws a plain RuntimeException for what its grammar cannot write
            throw GammaTraceException("The Gamma trace has no textual form", exception)
        }
    }

    private fun addToResource(executionTrace: ExecutionTrace, verificationCase: VerificationCaseDeclaration) {
        val resourceSet = resourceSetProvider.get()
        val modelDescription = resourceDescriptionManager.getResourceDescription(verificationCase.eResource())
        ResourceDescriptionsData.ResourceSetAdapter.installResourceDescriptionsData(resourceSet, ResourceDescriptionsData(listOf(modelDescription)))
        val resource = resourceFactory.createResource(URI.createURI(TRACE_RESOURCE_NAME))
        resourceSet.resources += resource
        resource.contents += executionTrace
    }

    private fun stepsOfTheComponent(trace: ReportTrace, roles: GammaTraceRoles): List<List<ReportStep>> {
        val componentSteps = mutableListOf<MutableList<ReportStep>>()
        var ended = true
        for (step in trace.steps) {
            if (ended) {
                componentSteps += mutableListOf<ReportStep>()
            }
            componentSteps.last() += step
            ended = roles.valuesOf(GammaTraceRole.StepEnd, trace.states[step.target]).all {
                it.value == ReportValue.Bool(true)
            }
        }
        return componentSteps
    }

    private fun createInitializationStep(
        trace: ReportTrace,
        roles: GammaTraceRoles,
        paths: InstancePaths,
    ): Step {
        return factory.createStep().also {
            it.acts += factory.createResetAct()
            it.asserts += createCallAssertions(trace.initial.calls, roles, paths)
            it.asserts += createStateAssertions(trace.states[trace.initial.state], roles, paths)
        }
    }

    private fun createStep(
        trace: ReportTrace,
        steps: List<ReportStep>,
        roles: GammaTraceRoles,
        paths: InstancePaths,
    ): Step {
        val calls = steps.flatMap {
            it.calls
        }
        val lastState = trace.states[steps.last().target]
        return factory.createStep().also { step ->
            step.acts += flatten(calls).filter {
                roles.hasRole(it, GammaTraceRole.ReceivedEvent)
            }.map {
                createInputAct(it, paths)
            }
            createTimeElapseAct(trace, steps, roles)?.let {
                step.acts += it
            }
            step.acts += factory.createScheduleAct()
            step.asserts += createCallAssertions(calls, roles, paths)
            step.asserts += createStateAssertions(lastState, roles, paths)
        }
    }

    private fun createTimeElapseAct(
        trace: ReportTrace,
        steps: List<ReportStep>,
        roles: GammaTraceRoles,
    ): Act? {
        if (roles.isAbsent(GammaTraceRole.StepDuration)) {
            return null
        }
        val elapsed = steps.map {
            durationOf(it, trace.states[it.target], roles)
        }.reduce(Fraction::plus)
        val timeUnit = roles.valuesOf(GammaTraceRole.TimeUnit, trace.states[steps.last().target]).firstOrNull()
        if (elapsed == Fraction.ZERO || timeUnit == null) {
            return null
        }
        val milliseconds = Fraction.of(elapsed.numerator * integerOf(timeUnit).toBigInteger(), elapsed.denominator)
        if (milliseconds.numerator.bitLength() >= Int.SIZE_BITS || milliseconds.denominator.bitLength() >= Int.SIZE_BITS) {
            throw GammaTraceException("The elapsed time of $milliseconds ms does not fit an elapse")
        }
        return factory.createTimeElapseAct().also {
            it.time = milliseconds.numerator.toInt()
            it.denominator = milliseconds.denominator.toInt()
        }
    }

    private fun durationOf(
        step: ReportStep,
        state: ReportState,
        roles: GammaTraceRoles,
    ): Fraction {
        val duration = roles.valuesOf(GammaTraceRole.StepDuration, state).firstOrNull() ?: return step.elapsed
        return Fraction.of(integerOf(duration).toLong())
    }

    private fun integerOf(value: ReportPropertyValue): Int {
        return (value.value as? ReportValue.Integer)?.value ?: throw GammaTraceException("'${value.property}' of '${value.self}' is no integer")
    }

    private fun createInputAct(call: ReportCall, paths: InstancePaths): Act {
        val path = eventPath(call, paths)
        val event = path.last() as EventDeclaration
        val port = paths.tracedPort(portPath(path)) ?: throw GammaTraceException("The received event '${event.name}' does not reach a port of the traced component")
        return factory.createRaiseEventAct().also {
            it.port = port
            it.event = event
        }
    }

    private fun createCallAssertions(
        calls: List<ReportCall>,
        roles: GammaTraceRoles,
        paths: InstancePaths,
    ): List<Expression> {
        return flatten(calls).mapNotNull {
            when {
                roles.hasRole(it, GammaTraceRole.FiredTransition) -> {
                    createFiredTransitionAssertion(it, paths)
                }
                roles.hasRole(it, GammaTraceRole.RaisedEvent) -> {
                    createRaiseAssertion(it, paths)
                }
                else -> {
                    null
                }
            }
        }
    }

    private fun createRaiseAssertion(call: ReportCall, paths: InstancePaths): Expression {
        val path = eventPath(call, paths)
        return factory.createRaiseEventAct().also {
            it.instance = createInstanceReference(path)
            it.port = portPath(path).last() as PortDeclaration
            it.event = path.last() as EventDeclaration
        }
    }

    // a transition into a history node without an id has no fired-transition form, the asserted states show where it led
    private fun createFiredTransitionAssertion(call: ReportCall, paths: InstancePaths): Expression? {
        val path = paths.resolve(call.self)
        val transition = path.last() as? Transition ?: throw GammaTraceException("The fired '${call.self}' is no Gamma transition")
        val from = transition.from
        val to = transition.to
        if (transition.name == null && (from !is State || to !is State)) {
            return null
        }
        return factory.createFiredTransitionExpression().also {
            it.instance = createInstanceReference(path)
            if (transition.name != null) {
                it.transition = transition
                return@also
            }
            it.from = from as State
            it.to = to as State
            if (GammaUtils.findTransitions(from, to, null).size > 1) {
                it.trigger = EcoreUtil.copy(transition.trigger)
            }
        }
    }

    private fun eventPath(call: ReportCall, paths: InstancePaths): List<EObject> {
        return call.arguments.values.filterIsInstance<ReportValue.Text>().mapNotNull {
            paths.resolveOrNull(it.value)
        }.singleOrNull {
            it.last() is EventDeclaration
        } ?: throw GammaTraceException("The call of '${call.transition}' on '${call.self}' names no one Gamma event")
    }

    private fun portPath(eventPath: List<EObject>): List<EObject> {
        return eventPath.dropLastWhile {
            it !is PortDeclaration
        }
    }

    private fun createStateAssertions(
        state: ReportState,
        roles: GammaTraceRoles,
        paths: InstancePaths,
    ): List<Expression> {
        val activeStates = roles.valuesOf(GammaTraceRole.ActiveState, state).filter {
            it.value != ReportValue.Null
        }.map {
            activeStatePath(it, paths)
        }
        val stateAssertions = activeStates.sortedWith(MODEL_ORDER).map { path ->
            val activeState = path.last() as State
            factory.createStateReferenceExpression().also {
                it.instance = createInstanceReference(path)
                it.region = activeState.eContainer() as Region
                it.state = activeState
            }
        }
        val variableValues = roles.valuesOf(GammaTraceRole.VariableValue, state).map {
            VariableValue(variablePath(it, paths), it.value)
        }
        val variableAssertions = variableValues.sortedWith(compareBy(MODEL_ORDER) { it.path }).map { variableValue ->
            val variable = variableValue.path.last() as VariableDeclaration
            factory.createComparisonOperator().also {
                it.left = factory.createVariableReferenceExpression().also { reference ->
                    reference.instance = createInstanceReference(variableValue.path)
                    reference.variable = variable
                }
                it.op = ComparisonOp.EQ
                it.right = createValue(variable, variableValue.value)
            }
        }
        return stateAssertions + variableAssertions
    }

    private fun activeStatePath(value: ReportPropertyValue, paths: InstancePaths): List<EObject> {
        return (value.value as? ReportValue.Text)?.let {
            paths.resolveOrNull(it.value)
        }?.takeIf {
            it.last() is State
        } ?: throw GammaTraceException("The active state of '${value.self}' is no Gamma state")
    }

    private fun variablePath(value: ReportPropertyValue, paths: InstancePaths): List<EObject> {
        return paths.resolve(value.self).takeIf {
            it.last() is VariableDeclaration
        } ?: throw GammaTraceException("'${value.self}', whose value is observed, is no Gamma variable")
    }

    private class VariableValue(
        val path: List<EObject>,
        val value: ReportValue,
    )

    // a path starts at the case's component, in whose scope a trace names everything
    private fun createInstanceReference(path: List<EObject>): ComponentInstanceReference? {
        val instances = path.drop(1).takeWhile {
            it is ComponentInstance
        }.filterIsInstance<ComponentInstance>()
        return instances.foldRight(null as ComponentInstanceReference?) { instance, child ->
            factory.createComponentInstanceReference().also {
                it.instance = instance
                it.child = child
            }
        }
    }

    private fun createValue(variable: VariableDeclaration, value: ReportValue): Expression {
        if (GammaUtils.resolveType(variable.type) is BooleanType) {
            return factory.createLiteralBoolean().also {
                it.isValue = (value as? ReportValue.Bool)?.value ?: throw GammaTraceException("Variable '${variable.name}' holds $value, not a boolean")
            }
        }
        val number = (value as? ReportValue.Integer)?.value ?: throw GammaTraceException("Variable '${variable.name}' holds $value, not an integer")
        if (number == Int.MIN_VALUE) {
            throw GammaTraceException("Variable '${variable.name}' holds $number, which has no literal")
        }
        val literal = factory.createLiteralInteger().also {
            it.value = abs(number)
        }
        if (number >= 0) {
            return literal
        }
        return factory.createArithmeticUnaryOperator().also {
            it.op = UnaryOp.MINUS
            it.body = literal
        }
    }

    private fun flatten(calls: List<ReportCall>): List<ReportCall> {
        return calls.flatMap {
            listOf(it) + flatten(it.calls)
        }
    }

    private class InstancePaths(
        private val verificationCase: VerificationCaseDeclaration,
        private val nameMap: GammaNameMap,
    ) {
        fun resolveOrNull(path: String): List<EObject>? {
            val names = path.split('.')
            if (names.first() != InstanceNames.ROOT_FEATURE_NAME) {
                return null
            }
            return nameMap.resolveOrNull(verificationCase, names.drop(1))
        }

        fun resolve(path: String): List<EObject> {
            return resolveOrNull(path) ?: throw GammaTraceException("Instance path '$path' has no Gamma element")
        }

        fun tracedPort(path: List<EObject>): PortDeclaration? {
            val instances = path.filterIsInstance<ComponentInstance>()
            var port = path.last() as PortDeclaration
            for (index in instances.lastIndex downTo 0) {
                val instance = instances[index]
                val container = if (index == 0) {
                    path.first()
                } else {
                    instances[index - 1].component
                }
                // an adapter offers its wrapped component's ports as its own
                if (container is AsynchronousAdapterDeclaration && container.wrappedComponent == instance) {
                    continue
                }
                val composite = container as? CompositeComponentDeclaration ?: return null
                val binding = composite.bindings.firstOrNull {
                    it.boundPort.instance == instance && it.boundPort.port == port
                } ?: return null
                port = binding.port
            }
            return port
        }
    }

    companion object {
        private const val TRACE_RESOURCE_NAME = "trace.get"

        private val MODEL_ORDER = Comparator<List<EObject>> { left, right ->
            val leftIndices = left.map {
                it.eContainer().eContents().indexOf(it)
            }
            val rightIndices = right.map {
                it.eContainer().eContents().indexOf(it)
            }
            val firstDifference = leftIndices.zip(rightIndices).firstOrNull {
                it.first != it.second
            }
            firstDifference?.let {
                it.first.compareTo(it.second)
            } ?: leftIndices.size.compareTo(rightIndices.size)
        }
    }
}
