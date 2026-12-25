/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import hu.bme.mit.semantifyr.compiler.pipeline.CompilationInstrumenter
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceNames
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.copy
import hu.bme.mit.semantifyr.coverage.MutantKind
import hu.bme.mit.semantifyr.coverage.recording.createKeptVariable
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SelfReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.xtext.EcoreUtil2

const val UNMUTATED = 0

class MutantInstrumenter(
    private val mutants: List<SourceMutant>,
    private val builtinSymbolResolver: BuiltinSymbolResolver,
) : CompilationInstrumenter {

    lateinit var selector: VariableDeclaration
        private set

    val selectorValues = linkedMapOf<String, Int>()

    val neverPlaced: Set<String>
        get() {
            return idsOf(mutants) - selectorValues.keys
        }

    private val byDeclaration = mutants.groupBy(SourceMutant::declaration)

    private lateinit var inlinedOxsts: InlinedOxsts

    // any value while the optimizer runs, so that no pass can take the selector for a constant
    override fun instantiated(context: InstantiatedCompilationContext, evaluatorProvider: CompileTimeExpressionEvaluatorProvider) {
        inlinedOxsts = context.inlinedOxsts
        selector = createKeptVariable(
            "${InstanceNames.INSTANCE_NAME_SEPARATOR}mutant",
            builtinSymbolResolver.intDatatype(inlinedOxsts),
            OxstsFactory.createLiteralInteger(UNMUTATED),
            inlinedOxsts,
            builtinSymbolResolver,
        )
        for (branch in inlinedOxsts.initTransition.branches) {
            branch.steps.add(
                0,
                OxstsFactory.createHavocOperation().also {
                    it.reference = OxstsFactory.createElementReference(selector)
                },
            )
        }
    }

    override fun transitionInlined(
        transition: TransitionDeclaration,
        container: Instance,
        call: CallSuffixExpression,
        body: ChoiceOperation,
    ) {
        mutate(transition, call, transition.branches, body.branches)
    }

    override fun propertyInlined(
        property: PropertyDeclaration,
        call: CallSuffixExpression,
        body: Argument,
    ) {
        mutate(property, call, listOf(property.expression), listOf(body.expression))
    }

    private fun mutate(
        declaration: EObject,
        call: CallSuffixExpression,
        originals: List<EObject>,
        copies: List<EObject>,
    ) {
        val ofDeclaration = byDeclaration[declaration]
        if (ofDeclaration == null || belongsToOneMutant(call) || isOnlyTraced(call)) {
            return
        }
        val copyOf = mutableMapOf<EObject, EObject>()
        for ((original, copy) in originals.zip(copies)) {
            pair(original, copy, copyOf)
        }
        for (mutant in ofDeclaration) {
            val copy = copyOf.getValue(mutant.source)
            if (!decidesTheKindOfTheProperty(copy, call)) {
                apply(mutant, copy, copyOf)
            }
        }
    }

    // only references were rewritten, so everything around them still has the shape of the source
    private fun pair(
        original: EObject,
        copy: EObject,
        copyOf: MutableMap<EObject, EObject>,
    ) {
        copyOf[original] = copy
        if (original is ElementReference || original is SelfReference) {
            return
        }
        for (reference in original.eClass().eAllContainments) {
            if (reference.isMany) {
                for ((child, copiedChild) in (original.eGet(reference) as List<*>).zip(copy.eGet(reference) as List<*>)) {
                    pair(child as EObject, copiedChild as EObject, copyOf)
                }
            } else {
                val child = original.eGet(reference) as EObject? ?: continue
                val copiedChild = copy.eGet(reference) as EObject? ?: continue
                pair(child, copiedChild, copyOf)
            }
        }
    }

    // code that only one mutant runs needs no other, and would grow with every nesting
    private fun belongsToOneMutant(call: CallSuffixExpression): Boolean {
        return withContainers(call).zipWithNext().any { (inner, outer) ->
            when (outer) {
                is IfThenElse -> outer.then === inner && choosesOneMutant(outer.guard)
                is IfOperation -> outer.body === inner && choosesOneMutant(outer.guard)
                else -> false
            }
        }
    }

    // the trace reads a traced property into a variable, which no verdict depends on
    private fun isOnlyTraced(call: CallSuffixExpression): Boolean {
        return withContainers(call).any {
            it is VariableDeclaration && it.eContainer() === inlinedOxsts
        }
    }

    private fun choosesOneMutant(guard: Expression): Boolean {
        return guard is ComparisonOperator && guard.op == ComparisonOp.EQ && (guard.left as? ElementReference)?.element === selector
    }

    private fun decidesTheKindOfTheProperty(copy: EObject, call: CallSuffixExpression): Boolean {
        val containers = withContainers(copy) + withContainers(call)
        return containers.none { it is TemporalOperator } && containers.any { it === inlinedOxsts.property }
    }

    private fun withContainers(element: EObject): Sequence<EObject> {
        return generateSequence(element) {
            it.eContainer()
        }
    }

    private fun apply(
        mutant: SourceMutant,
        copy: EObject,
        copyOf: Map<EObject, EObject>,
    ) {
        val value = selectorValues.getOrPut(mutant.mutant.id) {
            selectorValues.size + 1
        }
        when (mutant.mutant.kind) {
            MutantKind.Removed -> skipIfChosen(copy as Operation, value)
            MutantKind.RemovedBranch -> {
                (copy as SequenceOperation).steps.add(0, OxstsFactory.createAssumptionOperation(selects(ComparisonOp.NOT_EQ, value)))
            }
            MutantKind.True -> wrap(copy as Expression) {
                OxstsFactory.createBooleanOperator(BooleanOp.OR, selects(ComparisonOp.EQ, value), it)
            }
            MutantKind.False -> wrap(copy as Expression) {
                OxstsFactory.createBooleanOperator(BooleanOp.AND, selects(ComparisonOp.NOT_EQ, value), it)
            }
            MutantKind.Operator -> {
                val replaced = withOtherOperator((copy as Expression).copy())
                wrap(copy) { original ->
                    OxstsFactory.createIfThenElse().also {
                        it.guard = selects(ComparisonOp.EQ, value)
                        it.then = replaced
                        it.`else` = original
                    }
                }
            }
            MutantKind.Swapped -> swapIfChosen(mutant.source as Operation, copyOf, value)
        }
    }

    private fun skipIfChosen(operation: Operation, value: Int) {
        val conditional = OxstsFactory.createIfOperation()
        EcoreUtil2.replace(operation, conditional)
        conditional.guard = selects(ComparisonOp.NOT_EQ, value)
        conditional.body = sequenceOf(operation)
    }

    private fun swapIfChosen(
        source: Operation,
        copyOf: Map<EObject, EObject>,
        value: Int,
    ) {
        val operation = copyOf.getValue(source) as Operation
        val later = OxstsFactory.createIfOperation().also {
            it.guard = selects(ComparisonOp.EQ, value)
            it.body = sequenceOf(operation.copy())
        }
        val sequence = copyOf.getValue(source.eContainer()) as SequenceOperation
        val next = withContainers(copyOf.getValue(checkNotNull(nextOf(source)))).first {
            it.eContainer() === sequence
        }
        sequence.steps.add(sequence.steps.indexOf(next) + 1, later)
        skipIfChosen(operation, value)
    }

    private fun sequenceOf(operation: Operation): SequenceOperation {
        return OxstsFactory.createSequenceOperation().also {
            it.steps += operation
        }
    }

    private fun wrap(expression: Expression, wrapperOf: (Expression) -> Expression) {
        val container = expression.eContainer()
        val feature = expression.eContainingFeature()
        if (feature.isMany) {
            @Suppress("UNCHECKED_CAST")
            val siblings = container.eGet(feature) as MutableList<EObject>
            val index = siblings.indexOf(expression)
            siblings.add(index, wrapperOf(expression))
        } else {
            container.eSet(feature, wrapperOf(expression))
        }
    }

    private fun withOtherOperator(expression: Expression): Expression {
        when (expression) {
            is BooleanOperator -> expression.op = replacementOf(expression.op)
            is ComparisonOperator -> expression.op = replacementOf(expression.op)
            is ArithmeticBinaryOperator -> expression.op = replacementOf(expression.op)
            else -> error("${expression::class.simpleName} has no operator to replace")
        }
        return expression
    }

    private fun selects(op: ComparisonOp, value: Int): Expression {
        return OxstsFactory.createComparisonOperator().also {
            it.op = op
            it.left = OxstsFactory.createElementReference(selector)
            it.right = OxstsFactory.createLiteralInteger(value)
        }
    }
}
