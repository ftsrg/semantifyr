/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.transformation

import com.google.inject.Inject
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalIrSerializer
import hu.bme.mit.semantifyr.backends.uppaal.ir.UppaalNta
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import org.eclipse.emf.ecore.EObject

data class UppaalArtifacts(
    val modelXml: String,
    val query: String,
    val clockEdges: Map<String, UppaalClockEdge>,
)

class UppaalModelTransformer @Inject constructor(
    private val uppaalPropertyTransformer: UppaalPropertyTransformer,
    private val uppaalDeclarationsBuilder: UppaalDeclarationsBuilder,
    private val uppaalTemplateBuilder: UppaalTemplateBuilder,
    private val uppaalIrSerializer: UppaalIrSerializer,
) {

    fun transform(inlinedOxsts: InlinedOxsts): UppaalArtifacts {
        val context = UppaalEmissionContext()
        val nta = buildNta(inlinedOxsts, context)
        val modelXml = uppaalIrSerializer.serialize(nta)
        val query = uppaalPropertyTransformer.transform(inlinedOxsts.property)
        return UppaalArtifacts(modelXml, query, context.clockEdges.toMap())
    }

    fun buildNta(inlinedOxsts: InlinedOxsts, context: UppaalEmissionContext): UppaalNta {
        val transitionVariables = collectTransitionVariables(inlinedOxsts)
        val allVariables = inlinedOxsts.variables + transitionVariables
        val enums = OxstsUtils.getEnumsUsedIn(inlinedOxsts)
        val declarations = uppaalDeclarationsBuilder.build(inlinedOxsts, allVariables, enums)
        val template = uppaalTemplateBuilder.build(inlinedOxsts, context)
        return UppaalNta(declarations, listOf(template))
    }

    private fun collectTransitionVariables(inlinedOxsts: InlinedOxsts): List<VariableDeclaration> {
        val result = mutableListOf<VariableDeclaration>()
        collectTransitionVariablesFrom(inlinedOxsts.initTransition, result)
        collectTransitionVariablesFrom(inlinedOxsts.mainTransition, result)
        return result
    }

    private fun collectTransitionVariablesFrom(
        root: EObject,
        sink: MutableList<VariableDeclaration>,
    ) {
        val iterator = root.eAllContents()
        while (iterator.hasNext()) {
            val next = iterator.next()
            if (next is LocalVarDeclarationOperation || OxstsUtils.isLoopVariable(next)) {
                sink += next as VariableDeclaration
            }
        }
    }

    companion object {
        const val TEMPLATE_NAME = "Model"
        const val STABLE_LOCATION_NAME = "Running"
        const val STARTING_LOCATION_NAME = "Start"
        const val STABLE_LOCATION_ID = "running"
        const val STARTING_LOCATION_ID = "start"
    }
}
