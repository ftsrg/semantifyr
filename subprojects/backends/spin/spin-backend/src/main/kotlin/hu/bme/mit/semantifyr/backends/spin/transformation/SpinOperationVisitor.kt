/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.transformation

import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import hu.bme.mit.semantifyr.backend.BackendUnsupportedException
import hu.bme.mit.semantifyr.backend.transformation.BackendOperationVisitor
import hu.bme.mit.semantifyr.backend.transformation.HavocValueCollector
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssumptionOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import hu.bme.mit.semantifyr.utils.text.IndentingStringBuilder

class SpinOperationVisitor @AssistedInject constructor(
    @param:Assisted private val builder: IndentingStringBuilder,
    private val spinExpressionTransformer: SpinExpressionTransformer,
    private val spinVariableTransformer: SpinVariableTransformer,
    private val havocValueCollector: HavocValueCollector,
) : BackendOperationVisitor<Unit>() {

    fun transform(operation: Operation) {
        visit(operation)
    }

    override fun visit(operation: SequenceOperation) {
        for (step in operation.steps) {
            visit(step)
        }
    }

    override fun visit(operation: ChoiceOperation) {
        builder.appendLine("if")
        for (branch in operation.branches) {
            renderChoiceBranch(branch)
        }
        builder.appendLine("fi;")
    }

    private fun renderChoiceBranch(branch: SequenceOperation) {
        if (branch.steps.isEmpty()) {
            builder.appendLine(":: skip")
            return
        }
        builder.appendLine(":: atomic {")
        builder.indented {
            // an option's first statement is its guard, and an if's else would become the option's else
            if (branch.steps.first() is IfOperation) {
                appendLine("skip;")
            }
            visit(branch)
        }
        builder.appendLine("}")
    }

    override fun visit(operation: AssignmentOperation) {
        val variable = OxstsUtils.requireVariableReference(operation.reference)
        val name = spinVariableTransformer.nameOf(variable)
        val rightHandSide = spinExpressionTransformer.transform(operation.expression)
        builder.appendLine("$name = $rightHandSide;")
    }

    override fun visit(operation: AssumptionOperation) {
        val guard = spinExpressionTransformer.transform(operation.expression)
        builder.appendLine("($guard);")
    }

    override fun visit(operation: IfOperation) {
        val guard = spinExpressionTransformer.transform(operation.guard)
        builder.appendLine("if")
        builder.appendLine(":: ($guard) ->")
        builder.indented {
            visit(operation.body)
        }
        renderIfElseBranch(operation.`else`)
        builder.appendLine("fi;")
    }

    private fun renderIfElseBranch(elseBranch: Operation?) {
        if (elseBranch == null) {
            builder.appendLine(":: else -> skip")
            return
        }
        builder.appendLine(":: else ->")
        builder.indented {
            visit(elseBranch)
        }
    }

    override fun visit(operation: LocalVarDeclarationOperation) {
        val name = spinVariableTransformer.nameOf(operation)
        val type = renderLocalType(operation)
        val initializer = operation.expression ?: error("Local variable ${operation.name} has no initializer")
        builder.appendLine("$type $name = ${spinExpressionTransformer.transform(initializer)};")
    }

    private fun renderLocalType(operation: LocalVarDeclarationOperation): String {
        val described = spinVariableTransformer.describe(operation)
        return when (described.kind) {
            SpinVariableKind.Integer -> "int"
            SpinVariableKind.Boolean -> "bool"
            SpinVariableKind.Enum -> "mtype:${spinVariableTransformer.nameOf(described.enumDeclaration!!)}"
        }
    }

    override fun visit(operation: HavocOperation) {
        havoc(OxstsUtils.requireVariableReference(operation.reference))
    }

    private fun havoc(variable: VariableDeclaration) {
        val described = spinVariableTransformer.describe(variable)
        when (described.kind) {
            SpinVariableKind.Boolean -> renderBooleanHavoc(described.name)
            SpinVariableKind.Enum -> renderEnumHavoc(described)
            SpinVariableKind.Integer -> renderIntegerHavoc(variable, described.name)
        }
    }

    private fun renderBooleanHavoc(name: String) {
        builder.appendLine("if")
        builder.appendLine(":: $name = false")
        builder.appendLine(":: $name = true")
        builder.appendLine("fi;")
    }

    private fun renderEnumHavoc(variable: SpinVariable) {
        val enum = variable.enumDeclaration
            ?: error("Enum-typed havoc target '${variable.name}' has no enum declaration")
        builder.appendLine("if")
        for (literal in enum.literals) {
            val literalName = spinVariableTransformer.nameOf(literal)
            builder.appendLine(":: ${variable.name} = $literalName")
        }
        builder.appendLine("fi;")
    }

    private fun renderIntegerHavoc(variable: VariableDeclaration, name: String) {
        val values = havocValueCollector.valuesFor(variable)
        builder.appendLine("if")
        for (value in values) {
            builder.appendLine(":: $name = $value")
        }
        builder.appendLine("fi;")
    }

    // testing for the last value before incrementing keeps the loop variable from wrapping
    override fun visit(operation: ForOperation) {
        val range = operation.rangeExpression as? RangeExpression
            ?: throw BackendUnsupportedException("Spin supports for-operations over ranges only")
        val loopVariable = spinVariableTransformer.nameOf(operation.loopVariable)
        val bound = spinVariableTransformer.boundNameOf(operation.loopVariable)
        val entered = if (range.isExclusive) {
            "($loopVariable < $bound)"
        } else {
            "($loopVariable <= $bound)"
        }
        val atLast = if (range.isExclusive) {
            "(($loopVariable + 1) == $bound)"
        } else {
            "($loopVariable == $bound)"
        }
        builder.appendLine("int $loopVariable = ${spinExpressionTransformer.transform(range.left)};")
        builder.appendLine("int $bound = ${spinExpressionTransformer.transform(range.right)};")
        builder.appendLine("do")
        builder.appendLine(":: $entered ->")
        builder.indented {
            visit(operation.body)
            appendLine("if")
            appendLine(":: $atLast -> break")
            appendLine(":: else -> $loopVariable = $loopVariable + 1")
            appendLine("fi;")
        }
        builder.appendLine(":: else -> break")
        builder.appendLine("od;")
    }

    interface Factory {
        fun create(builder: IndentingStringBuilder): SpinOperationVisitor
    }
}
