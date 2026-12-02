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

fun instancePath(instance: Instance): String {
    return instance.parentSequence().toList().asReversed().drop(1).joinToString(".") {
        it.domain.name
    }
}
