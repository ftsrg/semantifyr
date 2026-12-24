/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.transformation

import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import hu.bme.mit.semantifyr.backend.BackendUnsupportedException
import hu.bme.mit.semantifyr.backend.transformation.BackendOperationVisitor
import hu.bme.mit.semantifyr.backend.transformation.HavocValueCollector
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalEdge
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssumptionOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

class UppaalOperationVisitor @AssistedInject constructor(
    @param:Assisted private val context: UppaalEmissionContext,
    @param:Assisted("source") private val source: String,
    @param:Assisted("target") private val target: String,
    private val uppaalOperationVisitorFactory: Factory,
    private val uppaalExpressionTransformer: UppaalExpressionTransformer,
    private val uppaalGuardTransformer: UppaalGuardTransformer,
    private val uppaalVariableTransformer: UppaalVariableTransformer,
    private val havocValueCollector: HavocValueCollector,
) : BackendOperationVisitor<Unit>() {

    fun transform(operation: Operation) {
        visit(operation)
    }

    override fun visit(operation: SequenceOperation) {
        val steps = operation.steps
        if (steps.isEmpty()) {
            context.edges += UppaalEdge(source, target)
            return
        }
        var stepSource = source
        for ((index, step) in steps.withIndex()) {
            val stepTarget = if (index == steps.lastIndex) {
                target
            } else {
                context.freshCommitted("seq").id
            }
            uppaalOperationVisitorFactory.create(context, stepSource, stepTarget).transform(step)
            stepSource = stepTarget
        }
    }

    override fun visit(operation: ChoiceOperation) {
        val branches = operation.branches
        if (branches.isEmpty()) {
            context.edges += UppaalEdge(source, target, guard = "false")
            return
        }
        for (branch in branches) {
            visit(branch)
        }
    }

    override fun visit(operation: AssignmentOperation) {
        val variable = OxstsUtils.requireVariableReference(operation.reference)
        val name = uppaalVariableTransformer.nameOf(variable)
        if (uppaalVariableTransformer.kindOf(variable) == UppaalVariableKind.Clock) {
            renderClockReset(variable, name, operation)
            return
        }
        val assignment = "$name = ${uppaalExpressionTransformer.transform(operation.expression)}"
        context.edges += UppaalEdge(source, target, assignment = assignment)
    }

    private fun renderClockReset(
        variable: VariableDeclaration,
        name: String,
        operation: AssignmentOperation,
    ) {
        val literal = operation.expression as? LiteralInteger
        if (literal?.value != 0) {
            throw BackendUnsupportedException("Uppaal resets clock $name only to 0")
        }
        val location = context.freshClockLocation(UppaalClockEdge.Reset(variable))
        context.edges += UppaalEdge(source, location.id, assignment = "$name = 0")
        context.edges += UppaalEdge(location.id, target)
    }

    override fun visit(operation: AssumptionOperation) {
        renderGuarded(target, uppaalGuardTransformer.disjunctsOf(operation.expression))
    }

    private fun renderGuarded(
        to: String,
        guards: List<UppaalGuard>,
    ) {
        for (guard in guards) {
            val rendered = uppaalGuardTransformer.render(guard)
            if (guard.clockAtoms.isEmpty()) {
                context.edges += UppaalEdge(source, to, guard = rendered)
            } else {
                val location = context.freshClockLocation(UppaalClockEdge.Test(guard.clockAtoms))
                context.edges += UppaalEdge(source, location.id, guard = rendered)
                context.edges += UppaalEdge(location.id, to)
            }
        }
    }

    override fun visit(operation: IfOperation) {
        val guards = uppaalGuardTransformer.disjunctsOf(operation.guard)
        val negated = uppaalGuardTransformer.disjunctsOfNegated(operation.guard)
        renderIfBranch(guards, operation.body)
        renderElseBranch(negated, operation.`else`)
    }

    private fun renderIfBranch(
        guards: List<UppaalGuard>,
        body: Operation,
    ) {
        val thenEntry = context.freshCommitted("then")
        renderGuarded(thenEntry.id, guards)
        uppaalOperationVisitorFactory.create(context, thenEntry.id, target).transform(body)
    }

    private fun renderElseBranch(
        negatedGuards: List<UppaalGuard>,
        elseBranch: Operation?,
    ) {
        val elseEntry = context.freshCommitted("else")
        renderGuarded(elseEntry.id, negatedGuards)
        if (elseBranch == null) {
            context.edges += UppaalEdge(elseEntry.id, target)
            return
        }
        uppaalOperationVisitorFactory.create(context, elseEntry.id, target).transform(elseBranch)
    }

    override fun visit(operation: LocalVarDeclarationOperation) {
        val initExpression = operation.expression ?: error("Local variable ${operation.name} has no initializer")
        val name = uppaalVariableTransformer.nameOf(operation)
        val assignment = "$name = ${uppaalExpressionTransformer.transform(initExpression)}"
        context.edges += UppaalEdge(source, target, assignment = assignment)
    }

    override fun visit(operation: HavocOperation) {
        havoc(OxstsUtils.requireVariableReference(operation.reference))
    }

    private fun havoc(variable: VariableDeclaration) {
        val name = uppaalVariableTransformer.nameOf(variable)
        val described = uppaalVariableTransformer.describe(variable)
        when (described.kind) {
            UppaalVariableKind.Integer -> renderIntegerHavoc(variable, name)
            UppaalVariableKind.Boolean -> renderBooleanHavoc(name)
            UppaalVariableKind.Enum -> renderEnumHavoc(described, name)
            UppaalVariableKind.Clock -> throw BackendUnsupportedException("Uppaal does not support havoc on clock $name")
        }
    }

    private fun renderIntegerHavoc(variable: VariableDeclaration, name: String) {
        val values = havocValueCollector.valuesFor(variable)
        for (value in values) {
            context.edges += UppaalEdge(source, target, assignment = "$name = $value")
        }
    }

    private fun renderBooleanHavoc(name: String) {
        val selectName = context.freshHavocSelectName(name)
        context.edges += UppaalEdge(
            source,
            target,
            select = "$selectName : int[0, 1]",
            assignment = "$name = $selectName",
        )
    }

    private fun renderEnumHavoc(variable: UppaalVariable, name: String) {
        val enum = variable.enumDeclaration
            ?: error("Enum-typed havoc target '$name' has no enum declaration")
        val selectName = context.freshHavocSelectName(name)
        context.edges += UppaalEdge(
            source,
            target,
            select = "$selectName : int[0, ${enum.literals.size - 1}]",
            assignment = "$name = $selectName",
        )
    }

    // guarding the empty range first keeps the loop variable and its bound inside their declared range
    override fun visit(operation: ForOperation) {
        val range = operation.rangeExpression as? RangeExpression
            ?: throw BackendUnsupportedException("Uppaal supports for-operations over ranges only")
        val loopVariable = uppaalVariableTransformer.nameOf(operation.loopVariable)
        val bound = uppaalVariableTransformer.boundNameOf(operation.loopVariable)
        val first = uppaalExpressionTransformer.transform(range.left)
        val end = uppaalExpressionTransformer.transform(range.right)
        val loop = context.freshCommitted("loop")
        val iterated = context.freshCommitted("iterated")

        if (range.isExclusive) {
            context.edges += UppaalEdge(source, loop.id, guard = "$first < $end", assignment = "$loopVariable = $first, $bound = $end - 1")
            context.edges += UppaalEdge(source, target, guard = "$first >= $end")
        } else {
            context.edges += UppaalEdge(source, loop.id, guard = "$first <= $end", assignment = "$loopVariable = $first, $bound = $end")
            context.edges += UppaalEdge(source, target, guard = "$first > $end")
        }
        uppaalOperationVisitorFactory.create(context, loop.id, iterated.id).transform(operation.body)
        context.edges += UppaalEdge(iterated.id, loop.id, guard = "$loopVariable < $bound", assignment = "$loopVariable = $loopVariable + 1")
        context.edges += UppaalEdge(iterated.id, target, guard = "$loopVariable >= $bound")
    }

    interface Factory {
        fun create(
            context: UppaalEmissionContext,
            @Assisted("source") source: String,
            @Assisted("target") target: String,
        ): UppaalOperationVisitor
    }
}
