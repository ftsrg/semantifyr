/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.compiler.pipeline.CompilationObserver
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceNames
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.coverage.Step
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineChoiceFor
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

private const val FLAG_PREFIX = "${InstanceNames.INSTANCE_NAME_SEPARATOR}coverage${InstanceNames.INSTANCE_NAME_SEPARATOR}"

// a goal is met by a state in which all variables of one of its alternatives are true
typealias Goal = List<List<VariableDeclaration>>

abstract class Flags<F, G>(
    private val builtinSymbolResolver: BuiltinSymbolResolver,
) : CompilationObserver {

    protected lateinit var inlinedOxsts: InlinedOxsts
        private set

    private val flags = linkedMapOf<F, VariableDeclaration>()

    // the questions to ask of the compiled model, whose steps this makes start with every flag down
    abstract fun goals(): Map<G, Goal>

    override fun instantiated(context: InstantiatedCompilationContext, evaluatorProvider: CompileTimeExpressionEvaluatorProvider) {
        inlinedOxsts = context.inlinedOxsts
    }

    protected fun raise(key: F, sequence: SequenceOperation) {
        val flag = flags.getOrPut(key) {
            createVariable("${FLAG_PREFIX}${flags.size}")
        }
        sequence.steps.add(0, assign(flag, OxstsFactory.createLiteralBoolean(true)))
    }

    protected fun createVariable(name: String): VariableDeclaration {
        val variable = OxstsFactory.createVariableDeclaration().also {
            it.name = name
            it.typeSpecification = OxstsFactory.createTypeSpecification().also {
                it.domain = builtinSymbolResolver.boolDatatype(inlinedOxsts)
            }
            it.expression = OxstsFactory.createLiteralBoolean(false)
            it.annotation = OxstsFactory.createAnnotationContainer().also {
                it.annotations += OxstsFactory.createAnnotation().also {
                    it.declaration = builtinSymbolResolver.nonOptimizableAnnotation(inlinedOxsts)
                }
            }
        }
        inlinedOxsts.variables += variable
        return variable
    }

    protected fun assign(variable: VariableDeclaration, value: Expression): AssignmentOperation {
        return OxstsFactory.createAssignmentOperation().also {
            it.reference = OxstsFactory.createElementReference(variable)
            it.expression = value
        }
    }

    // a flag the optimizer left nowhere stands in code that cannot run
    protected fun flagsInModel(): Map<F, VariableDeclaration> {
        val raised = inlinedOxsts.eAllOfType<AssignmentOperation>().mapNotNull {
            (it.reference as? ElementReference)?.element
        }.toSet()
        inlinedOxsts.variables -= flags.values.filter {
            it !in raised
        }.toSet()
        return flags.filterValues {
            it in raised
        }
    }

    // a flag tells what the last step ran, so that it adds as few states as it can
    protected fun startStepsWith(assignments: () -> List<AssignmentOperation>) {
        for (branch in inlinedOxsts.mainTransition.branches) {
            branch.steps.addAll(0, assignments())
        }
    }
}

class BlockFlags(
    private val catalogue: LibraryCatalogue,
    builtinSymbolResolver: BuiltinSymbolResolver,
) : Flags<List<String>, List<String>>(builtinSymbolResolver) {

    override fun transitionInlined(
        transition: TransitionDeclaration,
        container: Instance,
        body: Operation,
    ) {
        if (!catalogue.contains(transition)) {
            return
        }
        for (operation in body.eAllOfType<IfOperation>().toList()) {
            val statement = catalogue.idOf(SourceLocation.originOf(operation))
            if (statement != null && operation.`else` == null) {
                operation.`else` = OxstsFactory.createSequenceOperation()
                raise(listOf(branchId(statement, ELSE)), operation.`else`)
            }
        }
        for (sequence in body.eAllOfType<SequenceOperation>().toList()) {
            val block = catalogue.blockOf(SourceLocation.originOf(sequence) as SequenceOperation) ?: continue
            raise(block.elements, sequence)
        }
    }

    override fun loopUnrolled(operation: InlineForOperation, bodies: List<Operation>) {
        if (operation !is InlineChoiceFor) {
            return
        }
        val statement = catalogue.idOf(SourceLocation.originOf(operation)) ?: return
        for ((index, body) in bodies.withIndex()) {
            val branch = if (index == 0) {
                FIRST_ELEMENT
            } else {
                LATER_ELEMENT
            }
            raise(listOf(branchId(statement, branch)), body as SequenceOperation)
        }
    }

    override fun goals(): Map<List<String>, Goal> {
        val flags = flagsInModel()
        startStepsWith {
            flags.values.map {
                assign(it, OxstsFactory.createLiteralBoolean(false))
            }
        }
        return flags.mapValues { (_, flag) ->
            listOf(listOf(flag))
        }
    }
}

data class PerformedBlock(
    val statement: String,
    val instance: Instance,
)

// one step after another, for the blocks that act: they write, or they are a call the trace shows
class StepFlags(
    private val catalogue: LibraryCatalogue,
    builtinSymbolResolver: BuiltinSymbolResolver,
    private val builtinAnnotationHandler: BuiltinAnnotationHandler,
    private val domainMemberCollectionProvider: DomainMemberCollectionProvider,
) : Flags<PerformedBlock, Step>(builtinSymbolResolver) {

    private val connected = mutableMapOf<Instance, Set<Instance>>()

    override fun instantiated(context: InstantiatedCompilationContext, evaluatorProvider: CompileTimeExpressionEvaluatorProvider) {
        super.instantiated(context, evaluatorProvider)
        val values = InstanceValues(evaluatorProvider, domainMemberCollectionProvider)
        for (instance in context.rootInstance.treeSequence()) {
            connected[instance] = values.of(instance).values.flatten().toSet()
        }
    }

    override fun transitionInlined(
        transition: TransitionDeclaration,
        container: Instance,
        body: Operation,
    ) {
        if (!catalogue.contains(transition)) {
            return
        }
        val isTraced = builtinAnnotationHandler.isTransitionTraced(transition)
        for (sequence in body.eAllOfType<SequenceOperation>().toList()) {
            val source = SourceLocation.originOf(sequence) as SequenceOperation
            val statement = catalogue.blockOf(source)?.statements?.firstOrNull() ?: continue
            val isTracedBody = isTraced && source.eContainer() === transition
            val acts = isTracedBody || source.steps.any {
                it is AssignmentOperation || it is HavocOperation
            }
            if (acts) {
                raise(PerformedBlock(statement, container), sequence)
            }
        }
    }

    override fun goals(): Map<Step, Goal> {
        val flags = flagsInModel()
        val previous = flags.values.withIndex().associate { (index, flag) ->
            flag to createVariable("${FLAG_PREFIX}previous$index")
        }
        startStepsWith {
            previous.map { (flag, variable) ->
                assign(variable, OxstsFactory.createElementReference(flag))
            } + flags.values.map {
                assign(it, OxstsFactory.createLiteralBoolean(false))
            }
        }
        val goals = linkedMapOf<Step, MutableList<List<VariableDeclaration>>>()
        for ((first, firstFlag) in flags) {
            for ((next, nextFlag) in flags) {
                if (areConnected(first.instance, next.instance)) {
                    goals.getOrPut(Step(first.statement, next.statement)) {
                        mutableListOf()
                    } += listOf(previous.getValue(firstFlag), nextFlag)
                }
            }
        }
        return goals
    }

    private fun areConnected(instance: Instance, other: Instance): Boolean {
        return instance === other || other in connected.getValue(instance) || instance in connected.getValue(other)
    }
}
