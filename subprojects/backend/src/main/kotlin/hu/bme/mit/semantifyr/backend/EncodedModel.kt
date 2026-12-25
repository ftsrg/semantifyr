/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend

import hu.bme.mit.semantifyr.backend.witness.InlinedWitness
import hu.bme.mit.semantifyr.backend.witness.WitnessClockValue
import hu.bme.mit.semantifyr.backend.witness.WitnessState
import hu.bme.mit.semantifyr.backend.witness.WitnessStateValue
import hu.bme.mit.semantifyr.compiler.pipeline.context.TraceMap
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.PropertyObservation
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses.ConeOfInfluenceComputation
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.variableWrites
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.MetaConstantExpressionEvaluator
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.lang.utils.SelfContainedResource
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.resource.Resource
import org.eclipse.emf.ecore.resource.impl.ResourceImpl
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.EcoreUtil2

class EncodedModel(
    val inlinedOxsts: InlinedOxsts,
    val traceMap: TraceMap,
    val absentVariables: Set<VariableDeclaration>,
    private val compiledModel: InlinedOxsts,
    private val originals: Map<EObject, EObject>,
) {

    fun <T : EObject> originalOf(element: T): T {
        @Suppress("UNCHECKED_CAST")
        return (originals[element] ?: element) as T
    }

    fun restore(witness: InlinedWitness): InlinedWitness {
        if (inlinedOxsts === compiledModel) {
            return witness
        }
        return InlinedWitness(
            initializedState = restore(witness.initializedState),
            transitionStates = witness.transitionStates.map {
                restore(it)
            },
            inlinedOxsts = compiledModel,
            absentVariables = absentVariables,
        )
    }

    private fun restore(state: WitnessState): WitnessState {
        return WitnessState(
            state.values.map {
                WitnessStateValue(originalOf(it.variable), it.value)
            },
            state.clockValues.map {
                WitnessClockValue(originalOf(it.variable), it.value)
            },
            state.elapsed,
        )
    }

    companion object {
        fun whole(inlinedOxsts: InlinedOxsts, traceMap: TraceMap): EncodedModel {
            return EncodedModel(inlinedOxsts, traceMap, emptySet(), inlinedOxsts, emptyMap())
        }

        fun observing(
            inlinedOxsts: InlinedOxsts,
            traceMap: TraceMap,
            observations: List<PropertyObservation.Recorded>,
        ): EncodedModel {
            val removedVariables = variablesOnlyOthersNeed(inlinedOxsts, traceMap, observations)
            val writes = inlinedOxsts.variableWrites(MetaConstantExpressionEvaluator())

            val copier = EcoreUtil.Copier()
            val copy = copier.copy(inlinedOxsts) as InlinedOxsts
            copier.copyReferences()
            for ((original, copied) in copier) {
                SourceLocation.recordOrigin(original, copied)
            }
            for (variable in removedVariables) {
                for (write in writes[variable].orEmpty()) {
                    EcoreUtil2.remove(copier[write])
                }
                EcoreUtil2.remove(copier[variable])
            }
            removeEmptyOperations(copy)
            holdBeside(inlinedOxsts, copy)

            return EncodedModel(
                inlinedOxsts = copy,
                traceMap = traceMap.copied(observations) {
                    copier.getValue(it) as VariableDeclaration
                },
                absentVariables = (traceMap.recordedProperties - observations.toSet()).map {
                    it.variable
                }.toSet(),
                compiledModel = inlinedOxsts,
                originals = copier.entries.associate {
                    it.value to it.key
                },
            )
        }

        // what the property, the calls, and the kept observations do not need was kept by the compiler for the left out ones alone
        private fun variablesOnlyOthersNeed(
            inlinedOxsts: InlinedOxsts,
            traceMap: TraceMap,
            observations: List<PropertyObservation.Recorded>,
        ): List<VariableDeclaration> {
            val variables = inlinedOxsts.eAllOfType<VariableDeclaration>().filterNot {
                OxstsUtils.isLoopVariable(it)
            }.toList()
            val needed = relevantVariables(inlinedOxsts, traceMap.observedVariables)
            val unrelated = variables.filterNot {
                it in needed
            }
            val kept = observations.map {
                it.variable
            }
            val remaining = relevantVariables(inlinedOxsts, traceMap.callVariables + kept + unrelated)
            return variables.filterNot {
                it in remaining
            }
        }

        private fun relevantVariables(inlinedOxsts: InlinedOxsts, observedVariables: Set<VariableDeclaration>): Set<VariableDeclaration> {
            return ConeOfInfluenceComputation(inlinedOxsts, MetaConstantExpressionEvaluator(), observedVariables).compute().relevantVariables
        }

        private fun removeEmptyOperations(inlinedOxsts: InlinedOxsts) {
            val innermostFirst = inlinedOxsts.eAllOfType<Operation>().toList().asReversed()
            for (operation in innermostFirst) {
                if (operation.eContainer() is SequenceOperation && isEmpty(operation)) {
                    EcoreUtil2.remove(operation)
                }
            }
        }

        private fun isEmpty(operation: Operation): Boolean {
            return when (operation) {
                is SequenceOperation -> operation.steps.isEmpty()
                is IfOperation -> isEmpty(operation.body) && operation.`else`?.let { isEmpty(it) } != false
                is ForOperation -> isEmpty(operation.body)
                is ChoiceOperation -> operation.branches.all {
                    isEmpty(it)
                }
                else -> false
            }
        }

        // the copy sees the libraries of the resource set, which never lists it, since the other backends read the set meanwhile
        private fun holdBeside(inlinedOxsts: InlinedOxsts, copy: InlinedOxsts) {
            val original = inlinedOxsts.eResource() ?: return
            val resource = ResourceImpl(original.uri)
            SelfContainedResource.mark(resource)
            (resource as Resource.Internal).basicSetResourceSet(original.resourceSet, null)
            resource.contents += copy
        }
    }
}
