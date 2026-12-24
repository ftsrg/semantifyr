/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.transformation

import com.google.inject.Inject
import hu.bme.mit.semantifyr.backend.transformation.IntegerRangeChecker
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalDeclarations
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalVariableDecl
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses.IntegerRange
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

// 31 bits, so that x + 1 or x * 2 cannot wrap Uppaal's 32-bit arithmetic before its range check stops the run
private val HEADROOM_RANGE = IntegerRange(-(1L shl 30), (1L shl 30) - 1)

class UppaalDeclarationsBuilder @Inject constructor(
    private val uppaalVariableTransformer: UppaalVariableTransformer,
    private val uppaalExpressionTransformer: UppaalExpressionTransformer,
    private val integerRangeChecker: IntegerRangeChecker,
) {

    fun build(
        inlinedOxsts: InlinedOxsts,
        variables: List<VariableDeclaration>,
        enums: List<EnumDeclaration>,
    ): UppaalDeclarations {
        val typedefs = buildEnumLiteralConstants(enums)
        val variableDeclarations = mutableListOf<UppaalVariableDecl>()
        for (variable in variables) {
            variableDeclarations += renderVariable(inlinedOxsts, variable)
            if (OxstsUtils.isLoopVariable(variable)) {
                variableDeclarations += renderBound(inlinedOxsts, variable)
            }
        }
        return UppaalDeclarations(typedefs, variableDeclarations)
    }

    fun declaredRangeOf(variable: VariableDeclaration, inlinedOxsts: InlinedOxsts): IntegerRange {
        return integerRangeChecker.rangeOf(variable, inlinedOxsts) ?: HEADROOM_RANGE
    }

    private fun renderVariable(inlinedOxsts: InlinedOxsts, variable: VariableDeclaration): UppaalVariableDecl {
        val described = uppaalVariableTransformer.describe(variable)
        val typeName = renderTypeName(inlinedOxsts, variable, described.kind)
        val initialValue = if (described.kind == UppaalVariableKind.Clock) {
            null
        } else {
            renderInitialValue(variable)
        }
        return UppaalVariableDecl(typeName, described.name, initialValue)
    }

    // the bound holds the last value of the range, which the loop variable takes too, so they share a range
    private fun renderBound(inlinedOxsts: InlinedOxsts, loopVariable: VariableDeclaration): UppaalVariableDecl {
        val typeName = renderTypeName(inlinedOxsts, loopVariable, UppaalVariableKind.Integer)
        return UppaalVariableDecl(typeName, uppaalVariableTransformer.boundNameOf(loopVariable))
    }

    private fun renderTypeName(
        inlinedOxsts: InlinedOxsts,
        variable: VariableDeclaration,
        kind: UppaalVariableKind,
    ): String {
        return when (kind) {
            UppaalVariableKind.Clock -> "clock"
            // a declared range lifts the default 16-bit bound, and Uppaal reports an assignment outside it instead of a verdict
            UppaalVariableKind.Integer -> declaredRangeOf(variable, inlinedOxsts).let {
                "int[${it.lower},${it.upper}]"
            }
            UppaalVariableKind.Boolean -> "bool"
            // Enum literals are emitted as const-int aliases above; the var itself stores an int.
            UppaalVariableKind.Enum -> "int"
        }
    }

    private fun renderInitialValue(variable: VariableDeclaration): String? {
        if (variable is LocalVarDeclarationOperation || OxstsUtils.isLoopVariable(variable)) {
            return null
        }
        val expression = variable.expression ?: error("Variable ${variable.name} has no initializer")
        return uppaalExpressionTransformer.transform(expression)
    }

    private fun buildEnumLiteralConstants(enums: List<EnumDeclaration>): List<String> {
        val lines = mutableListOf<String>()
        for (enum in enums) {
            lines += "// enum ${uppaalVariableTransformer.nameOf(enum)}"
            enum.literals.forEachIndexed { index, literal ->
                val name = uppaalVariableTransformer.nameOf(literal)
                lines += "const int $name = $index;"
            }
        }
        return lines
    }
}
