/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.parentSequence
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternFunctionDeclaration

// a function's conflicts are the arguments for which its cases give several values
class PatternEvaluation(
    private val matches: Map<PatternDeclaration, List<PatternMatch>>,
    val functionConflicts: Map<PatternFunctionDeclaration, List<PatternMatch>>,
) {

    val patterns: Set<PatternDeclaration>
        get() = matches.keys

    fun matchesOf(pattern: PatternDeclaration): List<PatternMatch> {
        return matches[pattern] ?: error("Pattern '${pattern.name}' was not evaluated")
    }

}

class PatternMatch(
    val arguments: List<Instance>,
) {

    override fun toString(): String {
        return arguments.joinToString(", ", "(", ")") {
            instancePath(it)
        }
    }

}

// the path of features from the root feature, as the reports name an instance
private fun instancePath(instance: Instance): String {
    return instance.parentSequence().toList().asReversed().drop(1).joinToString(".") {
        it.domain.name
    }
}
