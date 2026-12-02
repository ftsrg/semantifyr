/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.artifact

import hu.bme.mit.semantifyr.compiler.pipeline.CompilationRequest
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluator
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.ArgumentTrace
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.TransitionCallTraceTransformer
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.TransitionTracerNames
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import java.nio.file.Path

class TransitionCallTraceTransformerTest {
    private val evaluatorProvider: CompileTimeExpressionEvaluatorProvider = mock()
    private val evaluator: CompileTimeExpressionEvaluator = mock()
    private val builtinSymbolResolver: BuiltinSymbolResolver = mock()
    private val typeEvaluatorProvider: ExpressionTypeEvaluatorProvider = mock()
    private val instance: Instance = mock()
    private val container: Instance = mock()

    private val boolDatatype = OxstsFactory.createDataTypeDeclaration().also {
        it.name = "bool"
    }
    private val nonOptimizableAnnotation = OxstsFactory.createAnnotationDeclaration().also {
        it.name = "NonOptimizable"
    }

    private val emptyCallExpression = OxstsFactory.createCallSuffixExpression()
    private val emptyBody = OxstsFactory.createSequenceOperation()

    private fun newTransformer(inlinedOxsts: InlinedOxsts = OxstsFactory.createInlinedOxsts()): TransitionCallTraceTransformer {
        whenever(evaluatorProvider.getEvaluator(any())).thenReturn(evaluator)
        whenever(builtinSymbolResolver.boolDatatype(any())).thenReturn(boolDatatype)
        whenever(builtinSymbolResolver.nonOptimizableAnnotation(any())).thenReturn(nonOptimizableAnnotation)
        return TransitionCallTraceTransformer(evaluatorProvider, builtinSymbolResolver, typeEvaluatorProvider, CompilationRequest(inlinedOxsts, Path.of("")))
    }

    @Test
    fun `a traced call sets a fresh tracer, a NonOptimizable bool starting false`() {
        val transformer = newTransformer()

        val operation = transformer.traceTransitionCall(
            instance,
            container,
            OxstsFactory.createTransitionDeclaration(),
            emptyCallExpression,
            emptyBody,
            emptyMap(),
        ).tracerAssignment

        assertThat((operation.expression as LiteralBoolean).isValue).isTrue
        val variable = (operation.reference as ElementReference).element as VariableDeclaration
        assertThat(variable.name).isEqualTo(TransitionTracerNames.tracerName(0))
        assertThat(variable.typeSpecification.domain).isSameAs(boolDatatype)
        assertThat((variable.expression as LiteralBoolean).isValue).isFalse
        val annotationDeclarations = variable.annotation.annotations.map {
            it.declaration
        }
        assertThat(annotationDeclarations).containsExactly(nonOptimizableAnnotation)
    }

    @Test
    fun `a run-time argument of a type no variable can record is an invariant violation`() {
        val transformer = newTransformer()
        val parameter = OxstsFactory.createParameterDeclaration().also {
            it.name = "elapsed"
            it.typeSpecification = OxstsFactory.createTypeSpecification().also { typeSpecification ->
                typeSpecification.domain = OxstsFactory.createDataTypeDeclaration().also { datatype ->
                    datatype.name = "clock"
                }
            }
        }
        val transition = OxstsFactory.createTransitionDeclaration().also {
            it.parameters += parameter
        }
        val callExpression = OxstsFactory.createCallSuffixExpression().also {
            it.arguments += OxstsFactory.createArgument().also { argument ->
                argument.expression = OxstsFactory.createLiteralInteger(0)
            }
        }
        val temporary = OxstsFactory.createLocalVarDeclarationOperation()

        assertThatThrownBy {
            transformer.traceTransitionCall(instance, container, transition, callExpression, emptyBody, mapOf(parameter to temporary))
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("No recording variable for a run-time argument of type 'clock'")
    }

    @Test
    fun `consecutive trace calls allocate distinct tracer variables`() {
        val transformer = newTransformer()

        val firstName = tracerVariableNameOf(transformer.traceTransitionCall(instance, container, OxstsFactory.createTransitionDeclaration(), emptyCallExpression, emptyBody, emptyMap()).tracerAssignment)
        val secondName = tracerVariableNameOf(transformer.traceTransitionCall(instance, container, OxstsFactory.createTransitionDeclaration(), emptyCallExpression, emptyBody, emptyMap()).tracerAssignment)
        val thirdName = tracerVariableNameOf(transformer.traceTransitionCall(instance, container, OxstsFactory.createTransitionDeclaration(), emptyCallExpression, emptyBody, emptyMap()).tracerAssignment)

        assertThat(listOf(firstName, secondName, thirdName)).containsExactly(
            TransitionTracerNames.tracerName(0),
            TransitionTracerNames.tracerName(1),
            TransitionTracerNames.tracerName(2),
        )
    }

    @Test
    fun `finalize on an empty transformer returns an empty map`() {
        val inlinedOxsts = OxstsFactory.createInlinedOxsts().also {
            it.mainTransition = OxstsFactory.createTransitionDeclaration()
        }

        val map = newTransformer(inlinedOxsts).finalize()

        assertThat(inlinedOxsts.variables).isEmpty()
        assertThat(inlinedOxsts.mainTransition.branches).isEmpty()
        val anyVariable: VariableDeclaration = mock()
        assertThatThrownBy {
            map.getTransitionCallTrace(anyVariable)
        }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `a traced call declares its tracer at once and resetTracers prepends resets to every main transition branch`() {
        val inlinedOxsts = OxstsFactory.createInlinedOxsts().also {
            it.mainTransition = OxstsFactory.createTransitionDeclaration().also { transition ->
                transition.branches += OxstsFactory.createSequenceOperation()
                transition.branches += OxstsFactory.createSequenceOperation()
            }
        }
        val transformer = newTransformer(inlinedOxsts)
        val firstAssignment = transformer.traceTransitionCall(instance, container, OxstsFactory.createTransitionDeclaration(), emptyCallExpression, emptyBody, emptyMap()).tracerAssignment
        val secondAssignment = transformer.traceTransitionCall(instance, container, OxstsFactory.createTransitionDeclaration(), emptyCallExpression, emptyBody, emptyMap()).tracerAssignment
        val firstVariable = (firstAssignment.reference as ElementReference).element as VariableDeclaration
        val secondVariable = (secondAssignment.reference as ElementReference).element as VariableDeclaration

        assertThat(inlinedOxsts.variables).containsExactly(firstVariable, secondVariable)

        transformer.resetTracers()

        for (branch in inlinedOxsts.mainTransition.branches) {
            val resetTargets = branch.steps.take(2).map {
                ((it as AssignmentOperation).reference as ElementReference).element as VariableDeclaration
            }
            assertThat(resetTargets).containsExactly(firstVariable, secondVariable)
            for (step in branch.steps.take(2)) {
                val literal = (step as AssignmentOperation).expression as LiteralBoolean
                assertThat(literal.isValue).isFalse
            }
        }
    }

    @Test
    fun `finalize returns a map that resolves recorded traces by tracer variable`() {
        val inlinedOxsts = inlinedOxstsWithOneBranch()
        val transformer = newTransformer(inlinedOxsts)
        val transition = OxstsFactory.createTransitionDeclaration()

        val operation = transformer.traceTransitionCall(instance, container, transition, emptyCallExpression, emptyBody, emptyMap()).tracerAssignment
        val variable = (operation.reference as ElementReference).element as VariableDeclaration
        inlinedOxsts.mainTransition.branches.single().steps += operation
        val map = transformer.finalize()

        val trace = map.getTransitionCallTrace(variable)
        assertThat(trace.transitionDeclaration).isSameAs(transition)
        assertThat(trace.self.instances).containsExactly(container)
        assertThat(trace.parent).isNull()
    }

    @Test
    fun `finalize drops the tracers whose assignment left the model`() {
        val inlinedOxsts = inlinedOxstsWithOneBranch()
        val transformer = newTransformer(inlinedOxsts)
        val calledAssignment = transformer.traceTransitionCall(instance, container, OxstsFactory.createTransitionDeclaration(), emptyCallExpression, emptyBody, emptyMap()).tracerAssignment
        val uncalledAssignment = transformer.traceTransitionCall(instance, container, OxstsFactory.createTransitionDeclaration(), emptyCallExpression, emptyBody, emptyMap()).tracerAssignment
        val calledVariable = (calledAssignment.reference as ElementReference).element as VariableDeclaration
        val uncalledVariable = (uncalledAssignment.reference as ElementReference).element as VariableDeclaration
        inlinedOxsts.mainTransition.branches.single().steps += calledAssignment
        transformer.resetTracers()

        val map = transformer.finalize()

        assertThat(inlinedOxsts.variables).containsExactly(calledVariable)
        val assignedVariables = inlinedOxsts.mainTransition.branches.single().steps.map {
            ((it as AssignmentOperation).reference as ElementReference).element
        }
        assertThat(assignedVariables).containsExactly(calledVariable, calledVariable)
        assertThat(map.getTransitionCallTrace(calledVariable).self.instances).containsExactly(container)
        assertThatThrownBy {
            map.getTransitionCallTrace(uncalledVariable)
        }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `positional arguments are traced against the parameters of the called transition`() {
        val inlinedOxsts = inlinedOxstsWithOneBranch()
        val transformer = newTransformer(inlinedOxsts)
        val parameter = OxstsFactory.createParameterDeclaration().also {
            it.name = "n"
        }
        val transition = OxstsFactory.createTransitionDeclaration().also {
            it.parameters += parameter
        }
        val argumentExpression = OxstsFactory.createLiteralInteger(3)
        val callExpression = OxstsFactory.createCallSuffixExpression().also {
            it.arguments += OxstsFactory.createArgument().also { argument ->
                argument.expression = argumentExpression
            }
        }
        whenever(evaluator.evaluate(argumentExpression)).thenReturn(IntegerEvaluation(3))
        val operation = transformer.traceTransitionCall(instance, container, transition, callExpression, emptyBody, emptyMap()).tracerAssignment
        val variable = (operation.reference as ElementReference).element as VariableDeclaration
        inlinedOxsts.mainTransition.branches.single().steps += operation
        val trace = transformer.finalize().getTransitionCallTrace(variable)

        assertThat(trace.arguments.single().parameterDeclaration).isSameAs(parameter)
        assertThat((trace.arguments.single() as ArgumentTrace.Constant).evaluation).isEqualTo(IntegerEvaluation(3))
    }

    @Test
    fun `named arguments are traced against the parameter of that name`() {
        val inlinedOxsts = inlinedOxstsWithOneBranch()
        val transformer = newTransformer(inlinedOxsts)
        val first = OxstsFactory.createParameterDeclaration().also {
            it.name = "first"
        }
        val second = OxstsFactory.createParameterDeclaration().also {
            it.name = "second"
        }
        val transition = OxstsFactory.createTransitionDeclaration().also {
            it.parameters += first
            it.parameters += second
        }
        val baseSecond = OxstsFactory.createParameterDeclaration().also {
            it.name = "second"
        }
        val secondExpression = OxstsFactory.createLiteralInteger(3)
        val callExpression = OxstsFactory.createCallSuffixExpression().also {
            it.arguments += OxstsFactory.createArgument().also { argument ->
                argument.parameter = baseSecond
                argument.expression = secondExpression
            }
        }
        whenever(evaluator.evaluate(secondExpression)).thenReturn(IntegerEvaluation(3))
        val operation = transformer.traceTransitionCall(instance, container, transition, callExpression, emptyBody, emptyMap()).tracerAssignment
        val variable = (operation.reference as ElementReference).element as VariableDeclaration
        inlinedOxsts.mainTransition.branches.single().steps += operation
        val trace = transformer.finalize().getTransitionCallTrace(variable)

        assertThat(trace.arguments.single().parameterDeclaration).isSameAs(second)
        assertThat((trace.arguments.single() as ArgumentTrace.Constant).evaluation).isEqualTo(IntegerEvaluation(3))
    }

    private fun inlinedOxstsWithOneBranch(): InlinedOxsts {
        return OxstsFactory.createInlinedOxsts().also {
            it.mainTransition = OxstsFactory.createTransitionDeclaration().also { transition ->
                transition.branches += OxstsFactory.createSequenceOperation()
            }
        }
    }

    private fun tracerVariableNameOf(operation: AssignmentOperation): String {
        val reference = operation.reference as ElementReference
        val variable = reference.element as VariableDeclaration
        return variable.name
    }
}
