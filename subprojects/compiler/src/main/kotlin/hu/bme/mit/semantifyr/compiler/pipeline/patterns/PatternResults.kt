/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.eclipse.emf.ecore.EObject

// what the patterns computed, which nothing reads before the stage has run: not instantiation, nor the stage's own export
@CompilationScoped
class PatternResults @Inject constructor() {

    private var evaluation: PatternEvaluation? = null

    private val derivedValues = HashMap<FeatureDeclaration, Map<Instance, Set<Instance>>>()

    private val matchSets = HashMap<PatternDeclaration, Set<List<Any>>>()

    fun publish(evaluation: PatternEvaluation) {
        this.evaluation = evaluation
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

    fun holds(
        pattern: PatternDeclaration,
        arguments: List<Any>,
        reader: EObject,
    ): Boolean {
        val matches = matchSets.getOrPut(pattern) {
            evaluationFor(pattern, reader).matchesOf(pattern).map {
                it.arguments
            }.toSet()
        }
        return arguments in matches
    }

    private fun evaluationFor(
        computed: NamedElement,
        reader: EObject,
    ): PatternEvaluation {
        return evaluation ?: sourceError(reader, "'${computed.name}' is computed by a pattern, which is evaluated after instantiation, so it cannot be read here")
    }

}
