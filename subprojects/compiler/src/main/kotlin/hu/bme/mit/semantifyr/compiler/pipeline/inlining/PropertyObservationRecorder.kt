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
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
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
    private val expressionCallInlinerFactory: ExpressionCallInliner.Factory,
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

    fun record(
        rootInstance: Instance,
        localInstanceDomains: Map<String, Set<Instance>>,
        variableCasts: MutableList<VariableCast>,
    ): List<PropertyObservation> {
        val expressionCallInliner = expressionCallInlinerFactory.create(rootInstance, localInstanceDomains, variableCasts)
        return rootInstance.treeSequence().filter {
            it.parent != null
        }.flatMap { instance ->
            observedPropertiesOf(instance).map {
                ObservedInstance(instance, it)
            }
        }.toList().mapIndexed { index, observed ->
            observe(observed, TransitionTracerNames.propertyName(index, observed.property.name), rootInstance, expressionCallInliner)
        }
    }

    private class ObservedInstance(
        val instance: Instance,
        val property: PropertyDeclaration,
    )

    private fun observedPropertiesOf(instance: Instance): List<PropertyDeclaration> {
        return domainMemberCollectionProvider.getMemberCollection(instance.domain).declarations.filterIsInstance<PropertyDeclaration>().filter {
            it.name != null && it.parameters.isEmpty() && builtinAnnotationHandler.isPropertyTraced(it)
        }
    }

    // the inliner and the evaluators need the call inside the model, so it is inlined as the recording variable's initializer
    private fun observe(
        observed: ObservedInstance,
        name: String,
        rootInstance: Instance,
        expressionCallInliner: ExpressionCallInliner,
    ): PropertyObservation {
        val property = observed.property
        val holder = transitionCallTraceTransformer.createRecordingVariable(name, property.returnType.domain, property)
        val initialValue = holder.expression
        inlinedOxsts.variables += holder
        holder.expression = OxstsFactory.createCallSuffixExpression().also {
            it.primary = OxstsFactory.createNavigationSuffixExpression().also { navigation ->
                navigation.primary = instanceReferenceProvider.getReference(observed.instance)
                navigation.member = property
            }
        }
        val value = inline(observed, holder, expressionCallInliner)
        if (!readsVariable(value)) {
            val evaluation = try {
                compileTimeExpressionEvaluatorProvider.evaluate(rootInstance, value)
            } catch (exception: EvaluationFailureException) {
                refuse(observed, "its value is not known at compile time (${exception.message})", exception)
            }
            inlinedOxsts.variables -= holder
            return PropertyObservation.Constant(observed.instance, property, evaluation)
        }
        val variable = if (holder.typeSpecification.domain === builtinSymbolResolver.anyDatatype(holder)) {
            transitionCallTraceTransformer.createRecordingVariable(name, expressionTypeEvaluatorProvider.evaluate(value).domain, property)
        } else {
            holder
        }
        holder.expression = initialValue
        inlinedOxsts.variables[inlinedOxsts.variables.indexOf(holder)] = variable
        for (branch in inlinedOxsts.initTransition.branches + inlinedOxsts.mainTransition.branches) {
            branch.steps += OxstsFactory.createAssignmentOperation().also {
                it.reference = OxstsFactory.createElementReference(variable)
                it.expression = value.copy()
            }
        }
        return PropertyObservation.Recorded(observed.instance, property, variable)
    }

    private fun inline(
        observed: ObservedInstance,
        holder: VariableDeclaration,
        expressionCallInliner: ExpressionCallInliner,
    ): Expression {
        val presenceCondition = try {
            expressionCallInliner.process(holder.expression)
        } catch (exception: IllegalStateException) {
            refuse(observed, exception.message ?: exception.toString(), exception)
        }
        if (presenceCondition != null) {
            refuse(observed, "it reads through a reference that may hold nothing")
        }
        val value = holder.expression
        for (part in value.eAllOfType<Expression>()) {
            when {
                part is TemporalOperator -> refuse(observed, "it is temporal")
                clockTestAnalysis.referencedClock(part) != null -> refuse(observed, "it reads a clock")
                part is ArithmeticBinaryOperator && part.isDivisionByPossibleZero() -> refuse(observed, "it divides by a value that may be zero")
                part is IndexingSuffixExpression && !isConstantIndex(part) -> refuse(observed, "it indexes an array by a run-time index, which may fall outside it")
            }
        }
        return value
    }

    private fun isConstantIndex(indexing: IndexingSuffixExpression): Boolean {
        val index = indexing.index ?: return false
        return constantExpressionEvaluatorProvider.getEvaluator(index).tryEvaluateTypedOrNull(IntegerEvaluation::class.java, index) != null
    }

    private fun readsVariable(value: Expression): Boolean {
        return value.eAllOfType<Expression>().any {
            (it is ElementReference && it.element is VariableDeclaration) || (it is NavigationSuffixExpression && it.member is VariableDeclaration)
        }
    }

    private fun refuse(
        observed: ObservedInstance,
        reason: String,
        cause: Exception? = null,
    ): Nothing {
        val path = observed.instance.pathFromRoot().joinToString(".") {
            it.domain.name
        }
        val location = SourceLocation.prefixFor(observed.property)
        throw IllegalStateException("${location}The observed property '${observed.property.name}' cannot be evaluated on $path: $reason.", cause)
    }

}
