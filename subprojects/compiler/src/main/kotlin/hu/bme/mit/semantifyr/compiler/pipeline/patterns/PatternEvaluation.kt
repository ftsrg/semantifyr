/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceNames
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.eclipse.emf.ecore.EObject

class PatternEvaluation(
    val matches: List<PatternMatches>,
) {

    val violations: List<PatternViolation>
        get() = matches.filter {
            it.pattern.isError
        }.flatMap { patternMatches ->
            patternMatches.matches.map {
                PatternViolation(patternMatches.pattern, it)
            }
        }

    fun matchesOf(pattern: PatternDeclaration): List<PatternMatch> {
        return matches.single {
            it.pattern == pattern
        }.matches
    }

}

class PatternMatches(
    val pattern: PatternDeclaration,
    val matches: List<PatternMatch>,
)

data class PatternMatch(
    val arguments: List<Instance>,
) {

    override fun toString(): String {
        return arguments.joinToString(", ", "(", ")") {
            instancePath(it)
        }
    }

}

class PatternViolation(
    val pattern: PatternDeclaration,
    val match: PatternMatch,
) {

    // the first argument's instance is located at the declaration that instantiated it
    val location: EObject
        get() = match.arguments.first().domain

    val message: String
        get() = "Error pattern '${pattern.name}' matches $match"

}

private fun instancePath(instance: Instance): String {
    return instance.name.removePrefix(InstanceNames.INSTANCE_NAME_SEPARATOR).replace(InstanceNames.INSTANCE_NAME_SEPARATOR, ".")
}
