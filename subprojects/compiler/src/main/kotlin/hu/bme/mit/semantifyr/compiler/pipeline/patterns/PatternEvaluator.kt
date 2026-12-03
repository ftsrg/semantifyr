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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import org.eclipse.emf.ecore.EObject

// a pattern is read once the instances exist, and never while a matching exports the bindings it would read itself through
@CompilationScoped
class PatternEvaluator @Inject constructor(
    private val patternMatcher: PatternMatcher,
    private val patternClauses: PatternClauses,
) {

    private var instanceTree: InstanceTree? = null

    private var definitions: Collection<PatternDefinition> = emptyList()

    private var session: PatternMatcher.Session? = null

    private var matching = false

    private val matches = HashMap<PatternMatcher.Request, List<PatternMatch>>()

    private val derivedValues = HashMap<FeatureDeclaration, Map<Instance, Set<Instance>>>()

    fun begin(
        instanceTree: InstanceTree,
        definitions: Collection<PatternDefinition>,
    ) {
        this.instanceTree = instanceTree
        this.definitions = definitions
    }

    fun evaluate(
        definitions: Collection<PatternDefinition>,
        reader: EObject,
    ) {
        val requests = definitions.map {
            PatternMatcher.Request(it, emptyMap())
        }.filter {
            it !in matches
        }
        if (requests.isNotEmpty()) {
            match(requests, definitions.first(), reader)
        }
    }

    fun matchesOf(
        definition: PatternDefinition,
        reader: EObject,
        inputs: Map<String, Any> = emptyMap(),
    ): List<PatternMatch> {
        val request = PatternMatcher.Request(definition, inputs)
        if (request !in matches) {
            match(listOf(request), definition, reader)
        }
        return matches.getValue(request)
    }

    fun valuesOf(
        feature: FeatureDeclaration,
        holder: Instance,
        reader: EObject,
    ): Set<Instance> {
        val values = derivedValues.getOrPut(feature) {
            val byHolder = LinkedHashMap<Instance, LinkedHashSet<Instance>>()
            for (match in matchesOf(feature, reader)) {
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
        val inputNames = patternClauses.inputsOf(pattern)
        val inputs = LinkedHashMap<String, Any>()
        val others = mutableListOf<Any>()
        for ((index, parameter) in pattern.parameters.withIndex()) {
            if (parameter.name in inputNames) {
                inputs[parameter.name] = arguments[index]
            } else {
                others += arguments[index]
            }
        }
        return matchesOf(pattern, reader, inputs).any {
            it.arguments == others
        }
    }

    private fun match(
        requests: List<PatternMatcher.Request>,
        read: PatternDefinition,
        reader: EObject,
    ) {
        val tree = instanceTree
        if (tree == null || matching) {
            sourceError(reader, "'${(read as NamedElement).name}' is computed by a pattern, which is evaluated after instantiation, so it cannot be read here")
        }
        matching = true
        try {
            val opened = session ?: patternMatcher.open(tree, definitions).also {
                session = it
            }
            matches += opened.matches(requests)
        } finally {
            matching = false
        }
    }

}
