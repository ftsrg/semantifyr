/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationRequest
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceReferenceProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.tryEvaluateTypedOrNull
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.copy
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.isDivisionByPossibleZero
import hu.bme.mit.semantifyr.compiler.pipeline.utils.pathFromRoot
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.clock.ClockTestAnalysis
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

sealed interface PropertyObservation {
    val instance: Instance
    val propertyDeclaration: PropertyDeclaration

    class Constant(
        override val instance: Instance,
        override val propertyDeclaration: PropertyDeclaration,
        val evaluation: ExpressionEvaluation,
    ) : PropertyObservation

    class Recorded(
        override val instance: Instance,
        override val propertyDeclaration: PropertyDeclaration,
        val variable: VariableDeclaration,
    ) : PropertyObservation
}

@CompilationScoped
class PropertyObservationRecorder @Inject constructor(
    private val expressionCallInlinerProvider: ExpressionCallInliner.Factory,
    private val domainMemberCollectionProvider: DomainMemberCollectionProvider,
    private val builtinAnnotationHandler: BuiltinAnnotationHandler,
    private val builtinSymbolResolver: BuiltinSymbolResolver,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val constantExpressionEvaluatorProvider: ConstantExpressionEvaluatorProvider,
    private val expressionTypeEvaluatorProvider: ExpressionTypeEvaluatorProvider,
    private val instanceReferenceProvider: InstanceReferenceProvider,
    private val clockTestAnalysis: ClockTestAnalysis,
    private val transitionCallTraceTransformer: TransitionCallTraceTransformer,
    request: CompilationRequest,
) {

    private val inlinedOxsts = request.inlinedOxsts

    private var observationCount = 0

    fun record(rootInstance: Instance) {
        val observations = rootInstance.treeSequence().filter {
            it.parent != null
        }.flatMap { instance ->
            observedPropertiesOf(instance).map {
                observe(rootInstance, instance, it)
            }
        }.toList()
        transitionCallTraceTransformer.observeProperties(observations)
    }

    private fun observedPropertiesOf(instance: Instance): List<PropertyDeclaration> {
        return domainMemberCollectionProvider.getMemberCollection(instance.domain).declarations.filterIsInstance<PropertyDeclaration>().filter {
            it.name != null && it.parameters.isEmpty() && builtinAnnotationHandler.isPropertyTraced(it)
        }
    }

    // the call is inlined in the recording variable's initializer, where the inliner and the evaluators can rewrite and read it
    private fun observe(
        rootInstance: Instance,
        instance: Instance,
        property: PropertyDeclaration,
    ): PropertyObservation {
        val name = TransitionTracerNames.propertyName(observationCount++, property.name)
        val holder = transitionCallTraceTransformer.createRecordingVariable(name, transitionCallTraceTransformer.classOrDatatypeOf(property.returnType?.domain), property)
        val initialValue = holder.expression
        inlinedOxsts.variables += holder
        holder.expression = OxstsFactory.createCallSuffixExpression().also {
            it.primary = OxstsFactory.createNavigationSuffixExpression().also { navigation ->
                navigation.primary = instanceReferenceProvider.getReference(instance)
                navigation.member = property
            }
        }
        inline(rootInstance, instance, property, holder)
        val value = holder.expression
        if (!readsVariable(value)) {
            val evaluation = try {
                compileTimeExpressionEvaluatorProvider.evaluate(rootInstance, value)
            } catch (exception: EvaluationFailureException) {
                refuse(property, instance, "its value is not known at compile time (${exception.message})")
            }
            inlinedOxsts.variables -= holder
            return PropertyObservation.Constant(instance, property, evaluation)
        }
        val variable = if (holder.typeSpecification.domain === builtinSymbolResolver.anyDatatype(holder)) {
            transitionCallTraceTransformer.createRecordingVariable(name, transitionCallTraceTransformer.classOrDatatypeOf(expressionTypeEvaluatorProvider.evaluate(value).domain), property)
        } else {
            holder
        }
        holder.expression = initialValue
        if (variable !== holder) {
            inlinedOxsts.variables[inlinedOxsts.variables.indexOf(holder)] = variable
        }
        for (branch in inlinedOxsts.initTransition.branches + inlinedOxsts.mainTransition.branches) {
            branch.steps += OxstsFactory.createAssignmentOperation().also {
                it.reference = OxstsFactory.createElementReference(variable)
                it.expression = value.copy()
            }
        }
        return PropertyObservation.Recorded(instance, property, variable)
    }

    private fun inline(
        rootInstance: Instance,
        instance: Instance,
        property: PropertyDeclaration,
        holder: VariableDeclaration,
    ) {
        val presenceCondition = try {
            expressionCallInlinerProvider.create(rootInstance).process(holder.expression)
        } catch (exception: IllegalStateException) {
            refuse(property, instance, exception.message ?: exception.toString())
        }
        if (presenceCondition != null) {
            refuse(property, instance, "it reads through a reference that may hold nothing")
        }
        val value = holder.expression
        for (part in sequenceOf(value) + value.eAllOfType<Expression>()) {
            when {
                part is TemporalOperator -> refuse(property, instance, "it is temporal")
                clockTestAnalysis.referencedClock(part) != null -> refuse(property, instance, "it reads a clock")
                part is ArithmeticBinaryOperator && part.isDivisionByPossibleZero() -> refuse(property, instance, "it divides by a value that may be zero")
                part is IndexingSuffixExpression && !isConstantIndex(part) -> refuse(property, instance, "it indexes an array by a run-time index, which may fall outside it")
            }
        }
    }

    private fun isConstantIndex(indexing: IndexingSuffixExpression): Boolean {
        val index = indexing.index ?: return false
        return constantExpressionEvaluatorProvider.getEvaluator(index).tryEvaluateTypedOrNull(IntegerEvaluation::class.java, index) != null
    }

    private fun readsVariable(value: Expression): Boolean {
        return (sequenceOf(value) + value.eAllOfType<Expression>()).any {
            (it is ElementReference && it.element is VariableDeclaration) || (it is NavigationSuffixExpression && it.member is VariableDeclaration)
        }
    }

    private fun refuse(
        property: PropertyDeclaration,
        instance: Instance,
        reason: String,
    ): Nothing {
        val path = instance.pathFromRoot().joinToString(".") {
            it.domain.name
        }
        sourceError(property, "The observed property '${property.name}' cannot be evaluated on $path: $reason.")
    }

}
