/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import tools.refinery.store.query.view.KeyOnlyView
import tools.refinery.store.representation.Symbol

class InstanceModelSymbols {

    private val views = LinkedHashMap<NamedElement, KeyOnlyView<Boolean>>()

    val symbols: Collection<Symbol<Boolean>>
        get() = views.values.map {
            it.symbol
        }

    val elements: Set<NamedElement>
        get() = views.keys

    fun viewOf(element: NamedElement): KeyOnlyView<Boolean> {
        return views.getOrPut(element) {
            KeyOnlyView(Symbol.of(element.name, arityOf(element)))
        }
    }

    private fun arityOf(element: NamedElement): Int {
        return when (element) {
            is ClassDeclaration -> 1
            is FeatureDeclaration -> 2
            else -> error("A pattern atom names a class, a feature, or a pattern, not '${element.name}'")
        }
    }

}
