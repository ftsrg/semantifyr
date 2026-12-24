/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.transformation

import com.google.inject.Inject
import hu.bme.mit.semantifyr.backend.transformation.WholeDelay
import hu.bme.mit.semantifyr.backend.transformation.WholeDelayLowering
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import hu.bme.mit.semantifyr.utils.text.IndentingStringBuilder

// pan reserves 1024 bytes for the state vector by default, and no variable takes more than four bytes of it
private const val DEFAULT_VECTOR_SIZE = 1024
private const val VARIABLE_SIZE_BOUND = 4

data class SpinArtifacts(
    val promela: String,
    val property: SpinProperty,
    val vectorSize: Int,
    val wholeDelay: WholeDelay?,
    val addedNames: Set<String>,
)

class SpinModelTransformer @Inject constructor(
    private val spinPropertyTransformer: SpinPropertyTransformer,
    private val spinDeclarationRenderer: SpinDeclarationRenderer,
    private val spinProctypeRenderer: SpinProctypeRenderer,
    private val wholeDelayLowering: WholeDelayLowering,
) {

    fun transform(inlinedOxsts: InlinedOxsts): SpinArtifacts {
        val wholeDelay = wholeDelayLowering.lower(inlinedOxsts)
        val globals = inlinedOxsts.variables
        val enums = OxstsUtils.getEnumsUsedIn(inlinedOxsts)
        val property = spinPropertyTransformer.transform(inlinedOxsts.property)

        val builder = IndentingStringBuilder()
        spinDeclarationRenderer.renderEnums(builder, enums)
        spinDeclarationRenderer.renderGlobals(builder, globals)
        spinDeclarationRenderer.renderStableFlag(builder)
        if (wholeDelay != null) {
            spinDeclarationRenderer.renderDelay(builder)
        }
        spinProctypeRenderer.renderInitProctype(builder, inlinedOxsts, wholeDelay)
        builder.appendLine()
        builder.appendLine("ltl p { ${property.ltl} }")

        val addedNames = setOf(
            SPIN_STABLE_FLAG,
        )
        return SpinArtifacts(builder.toString(), property, vectorSizeOf(inlinedOxsts), wholeDelay, addedNames)
    }

    // every loop holds its bound in a Promela variable of its own
    private fun vectorSizeOf(inlinedOxsts: InlinedOxsts): Int {
        val contents = inlinedOxsts.eAllContents().asSequence()
        val variables = contents.count {
            it is VariableDeclaration || it is ForOperation
        } + 1
        return DEFAULT_VECTOR_SIZE + VARIABLE_SIZE_BOUND * variables
    }
}
