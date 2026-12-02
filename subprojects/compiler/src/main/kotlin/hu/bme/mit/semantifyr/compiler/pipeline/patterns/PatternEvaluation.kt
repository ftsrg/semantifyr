/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.parentSequence
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition

class PatternEvaluation(
    private val matches: Map<PatternDefinition, List<PatternMatch>>,
) {

    fun matchesOf(definition: PatternDefinition): List<PatternMatch> {
        return matches[definition] ?: error("Pattern '${(definition as NamedElement).name}' was not evaluated")
    }

    companion object {
        val EMPTY = PatternEvaluation(emptyMap())
    }

}

// an argument is an instance or a value: a BigInteger, a Double, a Boolean, a String or an EnumLiteral
data class PatternMatch(
    val arguments: List<Any>,
) {

    val firstInstance: Instance?
        get() = arguments.firstNotNullOfOrNull {
            it as? Instance
        }

    override fun toString(): String {
        return arguments.joinToString(", ", "(", ")") {
            when (it) {
                is Instance -> instancePath(it)
                is EnumLiteral -> "${(it.eContainer() as NamedElement).name}::${it.name}"
                is String -> "\"$it\""
                else -> it.toString()
            }
        }
    }

}

// the path of features from the root feature, as the reports name an instance
fun instancePath(instance: Instance): String {
    return instance.parentSequence().toList().asReversed().drop(1).joinToString(".") {
        it.domain.name
    }
}
