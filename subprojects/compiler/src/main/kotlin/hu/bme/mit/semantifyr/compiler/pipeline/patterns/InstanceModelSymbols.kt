/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternValueTypes
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import tools.refinery.store.query.view.FilteredView
import tools.refinery.store.query.view.FunctionView
import tools.refinery.store.query.view.KeyOnlyView
import tools.refinery.store.representation.AnySymbol
import tools.refinery.store.representation.Symbol

// a class is a relation over its instances, a feature holding instances a relation from its holder, a data feature a function of its holder
class InstanceModelSymbols(
    private val patternValueTypes: PatternValueTypes,
) {

    private val relations = LinkedHashMap<NamedElement, KeyOnlyView<Boolean>>()
    private val functions = LinkedHashMap<FeatureDeclaration, FunctionView<Any>>()
    private val truths = LinkedHashMap<FeatureDeclaration, FilteredView<Any>>()

    val symbols: Collection<AnySymbol>
        get() = relations.values.map {
            it.symbol
        } + functions.values.map {
            it.symbol
        }

    val relationElements: Set<NamedElement>
        get() = relations.keys

    val dataFeatures: Set<FeatureDeclaration>
        get() = functions.keys

    fun relationViewOf(element: NamedElement): KeyOnlyView<Boolean> {
        return relations.getOrPut(element) {
            KeyOnlyView(Symbol.of(element.name, relationArityOf(element)))
        }
    }

    fun functionViewOf(feature: FeatureDeclaration): FunctionView<Any> {
        return functions.getOrPut(feature) {
            @Suppress("UNCHECKED_CAST")
            val valueType = valueClassOf(kindOf(feature)) as Class<Any>
            FunctionView(Symbol.of(feature.name, holderArityOf(feature), valueType))
        }
    }

    // a bool data feature called as a literal holds where its value is true
    fun truthViewOf(feature: FeatureDeclaration): FilteredView<Any> {
        return truths.getOrPut(feature) {
            FilteredView(functionViewOf(feature).symbol, "true") {
                it == true
            }
        }
    }

    fun kindOf(type: DomainDeclaration): PatternValueTypes.Kind {
        return patternValueTypes.kindOrNull(type) ?: error("Type '${type.name}' is no value a pattern computes on")
    }

    fun kindOf(feature: FeatureDeclaration): PatternValueTypes.Kind {
        return patternValueTypes.kindOrNull(feature) ?: error("Feature '${feature.name}' holds no value a pattern reads")
    }

    private fun holderArityOf(feature: FeatureDeclaration): Int {
        if (isGlobal(feature)) {
            return 0
        }
        return 1
    }

    private fun relationArityOf(element: NamedElement): Int {
        return when (element) {
            is ClassDeclaration -> 1
            is FeatureDeclaration -> holderArityOf(element) + 1
            else -> error("A pattern atom names a class, a feature, or a pattern, not '${element.name}'")
        }
    }

    companion object {

        fun isGlobal(feature: FeatureDeclaration): Boolean {
            return feature.eContainer() is OxstsModelPackage
        }

        fun valueClassOf(kind: PatternValueTypes.Kind): Class<*> {
            return when (kind) {
                PatternValueTypes.Kind.INT -> Int::class.javaObjectType
                PatternValueTypes.Kind.REAL -> Double::class.javaObjectType
                PatternValueTypes.Kind.BOOL -> Boolean::class.javaObjectType
                PatternValueTypes.Kind.STRING -> String::class.java
                PatternValueTypes.Kind.ENUM -> EnumLiteral::class.java
            }
        }

    }

}
