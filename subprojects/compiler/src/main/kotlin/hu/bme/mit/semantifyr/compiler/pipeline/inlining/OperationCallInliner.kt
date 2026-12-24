/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.CompilationArtifactManager
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.CompilationPass
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationStats
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.optimizers.NestedOperationOptimizer
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.checkInterrupted
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.utils.OperationVisitor
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssumptionOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineCall
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineChoiceFor
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineSeqFor
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInfinity
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import org.eclipse.xtext.EcoreUtil2
import kotlin.time.TimeSource.Monotonic.markNow

class OperationInlining(
    val optimization: OptimizationStats,
    val tracedCalls: List<TracedCall>,
)

class OperationCallInliner @AssistedInject constructor(
    @param:Assisted val instance: Instance,
    @param:Assisted private val localInstanceDomains: MutableMap<String, Set<Instance>>,
    @Assisted variableCasts: MutableList<VariableCast>,
    expressionCallInlinerFactory: ExpressionCallInliner.Factory,
    private val nestedOperationOptimizer: NestedOperationOptimizer,
    private val compilationArtifactManager: CompilationArtifactManager,
    private val inlineOperationExpander: InlineOperationExpander,
) {

    private val logger by loggerFactory()

    private val expressionCallInliner = expressionCallInlinerFactory.create(instance, localInstanceDomains, variableCasts)

    fun process(operation: Operation): OperationInlining {
        val mark = markNow()
        val inlining = Run().inline(operation)
        val elapsed = mark.elapsedNow()

        logger.debug {
            "OperationCallInliner.process: $elapsed total, ${inlining.optimization.passes.sumOf { it.runs }} nested-optimize call(s), ${inlining.optimization.duration} inside"
        }
        return inlining
    }

    private inner class Run : OperationVisitor<Unit>() {

        private val processorQueue = ArrayDeque<Operation>()

        // inlined sequences are spliced into their parent, so the enclosing traced call is kept per pending inline operation
        private val enclosingTraces = mutableMapOf<InlineOperation, TransitionCallTrace>()

        private val tracedCalls = mutableListOf<TracedCall>()

        private var nestedOptimization = OptimizationStats()

        fun inline(operation: Operation): OperationInlining {
            visit(operation)
            processAll()
            return OperationInlining(nestedOptimization, tracedCalls)
        }

        private fun processAll() {
            while (processorQueue.any()) {
                checkInterrupted()
                val next = processorQueue.removeFirst()
                visit(next)
            }
        }

        override fun visit(operation: SequenceOperation) {
            for (index in operation.steps.indices.reversed()) {
                processorQueue.addFirst(operation.steps[index])
            }
        }

        override fun visit(operation: ChoiceOperation) {
            for (index in operation.branches.indices.reversed()) {
                processorQueue.addFirst(operation.branches[index])
            }
        }

        override fun visit(operation: LocalVarDeclarationOperation) {
            operation.expression?.let {
                requirePresence(operation, expressionCallInliner.process(it))
            }
        }

        override fun visit(operation: ForOperation) {
            requirePresence(operation, expressionCallInliner.process(operation.rangeExpression))
            val range = operation.rangeExpression
            if (range is RangeExpression && (range.left is LiteralInfinity || range.right is LiteralInfinity)) {
                sourceError(range, "for requires a bounded range; the range is unbounded")
            }
            processorQueue.addFirst(operation.body)
        }

        override fun visit(operation: IfOperation) {
            requirePresence(operation, expressionCallInliner.process(operation.guard))
            processorQueue.addFirst(operation.body)
            if (operation.`else` != null) {
                processorQueue.addFirst(operation.`else`)
            }
        }

        override fun visit(operation: HavocOperation) {
            requirePresence(operation, expressionCallInliner.processWriteTarget(operation.reference))
        }

        override fun visit(operation: AssumptionOperation) {
            requirePresence(operation, expressionCallInliner.process(operation.expression))
        }

        override fun visit(operation: AssignmentOperation) {
            val targetPresence = expressionCallInliner.processWriteTarget(operation.reference)
            val valuePresence = expressionCallInliner.process(operation.expression)
            requirePresence(operation, targetPresence, valuePresence)
        }

        // a read through a holder that holds nothing has no value, so the operation evaluating it blocks
        private fun requirePresence(operation: Operation, vararg conditions: Expression?) {
            val presence = conditions.filterNotNull().reduceOrNull { left, right ->
                OxstsFactory.createBooleanOperator(BooleanOp.AND, left, right)
            } ?: return
            val assumption = OxstsFactory.createAssumptionOperation(presence)
            val parent = operation.eContainer()
            if (parent is SequenceOperation) {
                parent.steps.add(parent.steps.indexOf(operation), assumption)
                return
            }
            val sequence = OxstsFactory.createSequenceOperation()
            EcoreUtil2.replace(operation, sequence)
            sequence.steps += assumption
            sequence.steps += operation
        }

        override fun visit(operation: InlineCall) {
            performInlining(operation)
        }

        override fun visit(operation: InlineIfOperation) {
            performInlining(operation)
        }

        override fun visit(operation: InlineSeqFor) {
            performInlining(operation)
        }

        override fun visit(operation: InlineChoiceFor) {
            performInlining(operation)
        }

        private fun performInlining(operation: InlineOperation) {
            val expansion = inlineOperationExpander.expand(operation, instance, enclosingTraces.remove(operation), localInstanceDomains)
            tracedCalls += expansion.tracedCalls
            enclosingTraces += expansion.enclosingTraces
            val inlined = expansion.operation
            EcoreUtil2.replace(operation, inlined)

            val actualInlined = simplifyInlinedOperation(inlined)
            for (index in actualInlined.indices.reversed()) {
                processorQueue.addFirst(actualInlined[index])
            }

            compilationArtifactManager.commitStep(CompilationPass.OperationCallInlining)
        }

        private fun simplifyInlinedOperation(inlinedOperation: Operation): List<Operation> {
            nestedOptimization += nestedOperationOptimizer.optimize(inlinedOperation)

            val parent = inlinedOperation.eContainer()

            if (parent !is SequenceOperation || inlinedOperation !is SequenceOperation) {
                return listOf(inlinedOperation)
            }

            val index = parent.steps.indexOf(inlinedOperation)
            val internalInlined = ArrayList(inlinedOperation.steps)
            parent.steps.addAll(index, internalInlined)
            EcoreUtil2.remove(inlinedOperation)

            return internalInlined
        }

    }

    interface Factory {
        fun create(
            instance: Instance,
            localInstanceDomains: MutableMap<String, Set<Instance>>,
            variableCasts: MutableList<VariableCast>,
        ): OperationCallInliner
    }

}
