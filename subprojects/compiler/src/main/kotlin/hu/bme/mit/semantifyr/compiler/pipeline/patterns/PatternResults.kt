/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauses
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.eclipse.emf.ecore.EObject

// what the patterns computed, which nothing reads before the stage has run: not instantiation, nor the stage's own export
@CompilationScoped
class PatternResults @Inject constructor(
    private val patternEvaluator: PatternEvaluator,
    private val patternClauses: PatternClauses,
) {

    private var evaluation: PatternEvaluation? = null

    private var instanceTree: InstanceTree? = null

    private val givenMatchSets = HashMap<PatternDeclaration, HashMap<Map<String, Any>, Set<List<Any>>>>()

    private val derivedValues = HashMap<FeatureDeclaration, Map<Instance, Set<Instance>>>()

    private val matchSets = HashMap<PatternDeclaration, Set<List<Any>>>()

    fun publish(
        evaluation: PatternEvaluation,
        instanceTree: InstanceTree,
    ) {
        this.evaluation = evaluation
        this.instanceTree = instanceTree
    }

    // the values in the tree's order, as the matches come
    fun valuesOf(
        feature: FeatureDeclaration,
        holder: Instance,
        reader: EObject,
    ): Set<Instance> {
        val values = derivedValues.getOrPut(feature) {
            val byHolder = LinkedHashMap<Instance, LinkedHashSet<Instance>>()
            for (match in evaluationFor(feature, reader).matchesOf(feature)) {
                byHolder.getOrPut(match.arguments[0] as Instance) {
                    LinkedHashSet()
                } += match.arguments[1] as Instance
            }
            byHolder
        }
        return values[holder] ?: emptySet()
    }

    // a pattern with inputs is evaluated for each tuple of inputs a call gives, once the stage has run
    fun holds(
        pattern: PatternDeclaration,
        arguments: List<Any>,
        reader: EObject,
    ): Boolean {
        val inputNames = patternClauses.inputsOf(pattern)
        if (inputNames.isEmpty()) {
            val matches = matchSets.getOrPut(pattern) {
                evaluationFor(pattern, reader).matchesOf(pattern).map {
                    it.arguments
                }.toSet()
            }
            return arguments in matches
        }
        evaluationFor(pattern, reader)
        val inputs = LinkedHashMap<String, Any>()
        val others = mutableListOf<Any>()
        for ((index, parameter) in pattern.parameters.withIndex()) {
            if (parameter.name in inputNames) {
                inputs[parameter.name] = arguments[index]
            } else {
                others += arguments[index]
            }
        }
        val matches = givenMatchSets.getOrPut(pattern) {
            HashMap()
        }.getOrPut(inputs) {
            val result = patternEvaluator.evaluate(instanceTree!!, listOf(pattern), inputs)
            val division = result.divisionsByZero.firstOrNull()
            if (division != null) {
                val divider = PatternClauses.definitionOf(division) as NamedElement
                sourceError(division, "Pattern '${divider.name}' divides by zero")
            }
            result.evaluation.matchesOf(pattern).map {
                it.arguments
            }.toSet()
        }
        return others in matches
    }

    private fun evaluationFor(
        computed: NamedElement,
        reader: EObject,
    ): PatternEvaluation {
        return evaluation ?: sourceError(reader, "'${computed.name}' is computed by a pattern, which is evaluated after instantiation, so it cannot be read here")
    }

}
