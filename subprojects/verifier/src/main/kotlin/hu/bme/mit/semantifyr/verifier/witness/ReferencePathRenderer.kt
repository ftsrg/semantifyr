/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier.witness

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SelfReference

class ReferencePathRenderer @Inject constructor(
    private val oxstsQualifiedNameProvider: OxstsQualifiedNameProvider,
) {

    fun render(expression: Expression): String {
        return when (expression) {
            is SelfReference -> "self"
            is ElementReference -> oxstsQualifiedNameProvider.getFullyQualifiedNameString(expression.element)
            is NavigationSuffixExpression -> "${render(expression.primary)}.${expression.member.name}"
            is IndexingSuffixExpression -> {
                val index = expression.index as? LiteralInteger ?: error("a reported path indexes with an integer literal, found ${expression.index.eClass().name}")
                "${render(expression.primary)}[${index.value}]"
            }
            else -> error("a reported path is a reference, found ${expression.eClass().name}")
        }
    }

}
