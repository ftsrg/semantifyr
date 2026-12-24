/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationInstrumenter
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InferredTypeWriter
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceReferenceProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.RedefinitionAwareReferenceResolver
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceCollector
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.copy
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.parentSequence
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ArrayEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.ExpressionModalityEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeCompatibility
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineCall
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineChoiceFor
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineSeqFor
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration

class InlineExpansion(
    val operation: Operation,
    val tracedCalls: List<TracedCall>,
    val enclosingTraces: Map<InlineOperation, TransitionCallTrace>,
)

class InlineOperationExpander @Inject constructor(
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val expressionRewriter: ExpressionRewriter,
    private val instanceReferenceProvider: InstanceReferenceProvider,
    private val redefinitionAwareReferenceResolver: RedefinitionAwareReferenceResolver,
    private val builtinAnnotationHandler: BuiltinAnnotationHandler,
    private val builtinSymbolResolver: BuiltinSymbolResolver,
    private val transitionCallTraceTransformer: TransitionCallTraceTransformer,
    private val callTargetResolver: CallTargetResolver,
    private val localNameAllocator: LocalNameAllocator,
    private val instanceCollector: InstanceCollector,
    private val expressionModalityEvaluatorProvider: ExpressionModalityEvaluatorProvider,
    private val expressionTypeEvaluatorProvider: ExpressionTypeEvaluatorProvider,
    private val typeCompatibility: TypeCompatibility,
    private val inferredTypeWriter: InferredTypeWriter,
    private val compilationInstrumenter: CompilationInstrumenter,
) {

    fun expand(
        operation: InlineOperation,
        instance: Instance,
        enclosingTrace: TransitionCallTrace?,
        localInstanceDomains: MutableMap<String, Set<Instance>>,
    ): InlineExpansion {
        return Expansion(instance, enclosingTrace, localInstanceDomains).expand(operation)
    }

    private inner class Expansion(
        private val instance: Instance,
        private val enclosingTrace: TransitionCallTrace?,
        private val localInstanceDomains: MutableMap<String, Set<Instance>>,
    ) {

        private val tracedCalls = mutableListOf<TracedCall>()
        private val enclosingTraces = mutableMapOf<InlineOperation, TransitionCallTrace>()

        fun expand(operation: InlineOperation): InlineExpansion {
            val expansion = when (operation) {
                is InlineCall -> expandCall(operation)
                is InlineIfOperation -> expandIf(operation, instance)
                is InlineSeqFor -> expandSeqFor(operation)
                is InlineChoiceFor -> expandChoiceFor(operation)
                else -> sourceError(operation, "Unknown inline operation kind: ${operation::class.simpleName}")
            }
            if (enclosingTrace != null) {
                enclose(expansion, enclosingTrace)
            }
            return InlineExpansion(expansion, tracedCalls, enclosingTraces)
        }

        private fun enclose(operation: Operation, trace: TransitionCallTrace) {
            for (inlineOperation in operation.eAllOfType<InlineOperation>()) {
                enclosingTraces.putIfAbsent(inlineOperation, trace)
            }
        }

        private fun expandCall(operation: InlineCall): Operation {
            val callExpression = operation.callExpression as CallSuffixExpression

            return when (val target = callTargetResolver.resolve(callExpression, instance, localInstanceDomains)) {
                is CallTarget.DirectInstance -> inlineTransitionCall(
                    target.containerInstance,
                    transitionDeclarationOf(target.targetDeclaration, callExpression),
                    callExpression,
                )
                is CallTarget.VariableDispatch -> dispatchOverVariable(
                    transitionDeclarationOf(target.targetDeclaration, callExpression),
                    callExpression,
                    target,
                )
                is CallTarget.MissingOptional -> OxstsFactory.createSequenceOperation()
            }
        }

        private fun dispatchOverVariable(
            transitionDeclaration: TransitionDeclaration,
            callExpression: CallSuffixExpression,
            target: CallTarget.VariableDispatch,
        ): Operation {
            if (target.branches.isEmpty() && !target.dropsWhenAbsent) {
                sourceError(
                    callExpression,
                    "Variable '${target.variable.name}' has no candidate instances to dispatch the call over.",
                )
            }

            val dispatch = OxstsFactory.createChoiceOperation()
            for (branch in target.branches) {
                val candidateReference = instanceReferenceProvider.getReference(branch.candidateInstance)
                val inlinedBranch = inlineTransitionCall(
                    containerInstance = branch.containerInstance,
                    transitionDeclaration = transitionDeclaration,
                    callExpression = callExpression,
                )
                val guardedBranch = OxstsFactory.createSequenceOperation().also {
                    it.steps += OxstsFactory.createAssumptionOperation().also { assume ->
                        assume.expression = OxstsFactory.createComparisonOperator().also { cmp ->
                            cmp.op = ComparisonOp.EQ
                            cmp.left = target.containerReferenceExpression.copy()
                            cmp.right = candidateReference
                        }
                    }
                    it.steps += inlinedBranch
                }
                dispatch.branches += guardedBranch
            }
            if (target.dropsWhenAbsent) {
                dispatch.branches += OxstsFactory.createSequenceOperation().also {
                    it.steps += OxstsFactory.createAssumptionOperation(
                        OxstsFactory.createComparisonOperator().also { comparison ->
                            comparison.op = ComparisonOp.EQ
                            comparison.left = target.containerReferenceExpression.copy()
                            comparison.right = OxstsFactory.createLiteralNothing()
                        },
                    )
                }
            }
            return dispatch
        }

        private fun inlineTransitionCall(
            containerInstance: Instance,
            transitionDeclaration: TransitionDeclaration,
            callExpression: CallSuffixExpression,
        ): Operation {
            val containerInstanceReference = instanceReferenceProvider.getReference(containerInstance)

            val actualTransition = redefinitionAwareReferenceResolver.resolve(
                containerInstance.domain,
                transitionDeclaration,
            ) as TransitionDeclaration

            if (actualTransition.isAbstract) {
                sourceError(transitionDeclaration, "Transition '${NamingUtil.getName(actualTransition)}' is abstract and '${containerInstance.domain.name}' does not redefine it")
            }

            val arguments = bindArguments(actualTransition, callExpression)

            val inlined = OxstsFactory.createChoiceOperation().also {
                for (currentOperation in actualTransition.branches) {
                    val inlinedOperation = currentOperation.copy()
                    writeInferredLocalTypes(currentOperation, inlinedOperation)

                    expressionRewriter.rewriteExpressionsToContext(inlinedOperation, containerInstanceReference)
                    expressionRewriter.rewriteExpressionsToBindings(inlinedOperation, arguments.bindings)

                    it.branches += inlinedOperation
                }
            }
            compilationInstrumenter.transitionInlined(actualTransition, containerInstance, callExpression, inlined)

            val inlinedBranches = if (inlined.branches.size == 1) {
                inlined.branches.single()
            } else {
                inlined
            }

            val tracedCall = if (builtinAnnotationHandler.isTransitionTraced(actualTransition)) {
                transitionCallTraceTransformer.traceTransitionCall(
                    instance,
                    containerInstance,
                    actualTransition,
                    callExpression,
                    arguments.runtimeArguments,
                    enclosingTrace,
                )
            } else {
                null
            }
            tracedCall?.let {
                tracedCalls += it
                enclose(inlinedBranches, it.trace)
            }

            val steps = buildList {
                tracedCall?.let {
                    add(it.tracerAssignment)
                }
                addAll(arguments.runtimeArguments.values)
                tracedCall?.let {
                    addAll(it.argumentRecords)
                }
            }
            val body = if (steps.isEmpty()) {
                inlinedBranches
            } else {
                OxstsFactory.createSequenceOperation().also {
                    it.steps += steps
                    it.steps += inlinedBranches
                }
            }

            rewriteLocalVariables(body, containerInstance)

            return body
        }

        private fun rewriteLocalVariables(operation: Operation, containerInstance: Instance) {
            val localVars = operation.eAllOfType<LocalVarDeclarationOperation>().toList()
            for (localVar in localVars) {
                localVar.name = localNameAllocator.allocateInlinedName(localVar)
                val domain = localVar.typeSpecification?.domain
                val instances = instanceDomainOf(domain, containerInstance) ?: continue
                localInstanceDomains[localVar.name] = instances
                if (domain is FeatureDeclaration) {
                    // the inlined model cannot name a feature of the declaring class, the registered instances keep the narrower domain
                    localVar.typeSpecification.domain = domain.typeSpecification.domain
                }
            }
        }

        private fun expandSeqFor(operation: InlineSeqFor): Operation {
            val values = enumerateLoopRange(operation.rangeExpression, instance)
            val inlinedFor = OxstsFactory.createSequenceOperation()

            for (value in values) {
                inlinedFor.steps += unrollBody(operation, value)
            }
            compilationInstrumenter.loopUnrolled(operation, inlinedFor.steps)

            if (inlinedFor.steps.isEmpty()) {
                return if (operation.`else` == null) {
                    inlinedFor
                } else {
                    operation.`else`.copy()
                }
            }

            if (inlinedFor.steps.size == 1) {
                return inlinedFor.steps.single()
            }

            return inlinedFor
        }

        private fun expandChoiceFor(operation: InlineChoiceFor): Operation {
            val values = enumerateLoopRange(operation.rangeExpression, instance)
            val inlinedChoice = OxstsFactory.createChoiceOperation()

            for (value in values) {
                inlinedChoice.branches += unrollBody(operation, value)
            }
            compilationInstrumenter.loopUnrolled(operation, inlinedChoice.branches)

            if (inlinedChoice.branches.isEmpty()) {
                return if (operation.`else` == null) {
                    OxstsFactory.createSequenceOperation()
                } else {
                    operation.`else`.copy()
                }
            }

            if (inlinedChoice.branches.size == 1) {
                return inlinedChoice.branches.single()
            }

            return inlinedChoice
        }

        private fun unrollBody(operation: InlineForOperation, value: Expression): SequenceOperation {
            val inlinedBody = operation.body.copy()
            expressionRewriter.rewriteReferencesTo(operation.loopVariable, inlinedBody, value)
            for (localVar in inlinedBody.eAllOfType<LocalVarDeclarationOperation>().toList()) {
                val instanceDomain = localInstanceDomains[localVar.name]
                localVar.name = localNameAllocator.allocateInlinedName(localVar)
                if (instanceDomain != null) {
                    localInstanceDomains[localVar.name] = instanceDomain
                }
            }
            return inlinedBody
        }

    }

    private fun transitionDeclarationOf(
        targetDeclaration: NamedElement,
        callExpression: CallSuffixExpression,
    ): TransitionDeclaration {
        return targetDeclaration as? TransitionDeclaration ?: sourceError(
            callExpression,
            "Expected a transition declaration at call site, got ${targetDeclaration::class.simpleName}",
        )
    }

    private class RuntimeArgument(
        val position: Int,
        val parameter: ParameterDeclaration,
        val temporary: LocalVarDeclarationOperation,
    )

    private class ArgumentBinding(
        val runtimeArguments: Map<ParameterDeclaration, LocalVarDeclarationOperation>,
        val bindings: Map<ParameterDeclaration, Expression>,
    )

    // a runtime argument is evaluated once, before the body, so a write in the body does not change what the parameter reads
    private fun bindArguments(
        transitionDeclaration: TransitionDeclaration,
        callExpression: CallSuffixExpression,
    ): ArgumentBinding {
        val runtimeArguments = mutableListOf<RuntimeArgument>()
        val bindings = mutableMapOf<ParameterDeclaration, Expression>()

        for ((index, parameter) in transitionDeclaration.parameters.withIndex()) {
            val argument = OxstsUtils.getArgumentFor(callExpression.arguments, parameter, index)
            if (argument == null) {
                bindings[parameter] = expressionRewriter.omittedArgument(parameter, callExpression)
                continue
            }
            val isRuntimeArgument = expressionModalityEvaluatorProvider.evaluate(argument.expression) == Modality.RUNTIME
            if (parameter.isStatic && isRuntimeArgument) {
                sourceError(argument.expression, "The static parameter '${parameter.name}' takes a compile-time argument, but this argument is known only at run time.")
            }
            if (!isRuntimeArgument) {
                bindings[parameter] = argument.expression
                continue
            }
            val temporary = OxstsFactory.createLocalVarDeclarationOperation().also {
                it.name = parameter.name
                it.typeSpecification = parameter.typeSpecification.copy()
                it.expression = argument.expression.copy()
            }
            // an `any` parameter's local takes the argument's own type, so a traced call it is forwarded to records that type
            if (temporary.typeSpecification.domain === builtinSymbolResolver.anyDatatype(parameter)) {
                typeCompatibility.unwrappedDomain(expressionTypeEvaluatorProvider.evaluate(argument.expression))?.let {
                    temporary.typeSpecification.domain = it
                }
            }
            SourceLocation.recordOrigin(argument.expression, temporary)
            runtimeArguments += RuntimeArgument(callExpression.arguments.indexOf(argument), parameter, temporary)
            bindings[parameter] = OxstsFactory.createElementReference(temporary).also {
                SourceLocation.recordOrigin(argument.expression, it)
            }
        }

        return ArgumentBinding(
            runtimeArguments.sortedBy {
                it.position
            }.associate {
                it.parameter to it.temporary
            },
            bindings,
        )
    }

    // a copied local is typed in its original's context, where its initializer is typed before rewriting
    private fun writeInferredLocalTypes(original: Operation, copy: Operation) {
        val originals = original.eAllOfType<LocalVarDeclarationOperation>().toList()
        val copies = copy.eAllOfType<LocalVarDeclarationOperation>().toList()
        for ((copiedLocal, originalLocal) in copies.zip(originals)) {
            inferredTypeWriter.writeInferredType(copiedLocal, originalLocal)
        }
    }

    private fun instanceDomainOf(domain: DomainDeclaration?, holder: Instance): Set<Instance>? {
        return when {
            domain is ClassDeclaration -> instanceCollector.instancesOfType(holder.parentSequence().last(), domain)
            domain is FeatureDeclaration && OxstsUtils.isInstanceFeature(domain) -> {
                compileTimeExpressionEvaluatorProvider.getEvaluator(holder).evaluateInstances(OxstsFactory.createElementReference(domain))
            }
            else -> null
        }
    }

    private fun expandIf(operation: InlineIfOperation, instance: Instance): Operation {
        val evaluator = compileTimeExpressionEvaluatorProvider.getEvaluator(instance)

        val isTaken = evaluator.evaluateBoolean(operation.guard)
        compilationInstrumenter.conditionDecided(operation, isTaken)
        if (isTaken) {
            return operation.body.copy()
        }

        if (operation.`else` != null) {
            return operation.`else`.copy()
        }

        return OxstsFactory.createSequenceOperation()
    }

    private fun instancesOf(evaluation: ArrayEvaluation, rangeExpression: Expression): Set<Instance> {
        return evaluation.elements.flatMapTo(LinkedHashSet()) {
            (it as? InstanceEvaluation)?.instances ?: sourceError(rangeExpression, "inline for range must evaluate to instances or a bounded range; got an array of ${it::class.simpleName}")
        }
    }

    private fun enumerateLoopRange(rangeExpression: Expression, instance: Instance): List<Expression> {
        val evaluator = compileTimeExpressionEvaluatorProvider.getEvaluator(instance)
        val evaluation = evaluator.evaluate(rangeExpression)
        return when (evaluation) {
            is InstanceEvaluation -> evaluation.instances.map {
                instanceReferenceProvider.getReference(it)
            }
            is ArrayEvaluation -> instancesOf(evaluation, rangeExpression).map {
                instanceReferenceProvider.getReference(it)
            }
            is RangeEvaluation -> {
                if (!evaluation.isBounded) {
                    sourceError(rangeExpression, "inline for requires a bounded range; the range is unbounded")
                }
                (evaluation.lowerBound..evaluation.upperBound).map {
                    OxstsFactory.createLiteralInteger(it.toInt())
                }
            }
            else -> sourceError(
                rangeExpression,
                "inline for range must evaluate to instances or a bounded range; got ${evaluation::class.simpleName}",
            )
        }
    }

}
