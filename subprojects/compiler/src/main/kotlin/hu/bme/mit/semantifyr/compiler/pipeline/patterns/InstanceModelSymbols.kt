/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.Kind
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import tools.refinery.store.query.view.FilteredView
import tools.refinery.store.query.view.FunctionView
import tools.refinery.store.query.view.KeyOnlyView
import tools.refinery.store.representation.AnySymbol
import tools.refinery.store.representation.Symbol
import java.math.BigInteger

// a class is a relation over its instances, a feature holding instances a relation from its holder, a data feature a function of its holder per kind of value it holds
class InstanceModelSymbols(
    private val patternTypes: PatternTypes,
) {

    class ValueSymbol(
        val feature: FeatureDeclaration,
        val kind: Kind,
        val symbol: Symbol<Any>,
    )

    private val relations = LinkedHashMap<NamedElement, KeyOnlyView<Boolean>>()
    private val functions = LinkedHashMap<FeatureDeclaration, LinkedHashMap<Kind, FunctionView<Any>>>()
    private val truths = LinkedHashMap<FeatureDeclaration, FilteredView<Any>>()

    val symbols: Collection<AnySymbol>
        get() = relations.values.map {
            it.symbol
        } + functions.values.flatMap {
            it.values
        }.map {
            it.symbol
        }

    val relationElements: Set<NamedElement>
        get() = relations.keys

    val valueSymbols: List<ValueSymbol>
        get() = functions.flatMap { (feature, views) ->
            views.map { (kind, view) ->
                ValueSymbol(feature, kind, view.symbol)
            }
        }

    fun relationViewOf(element: NamedElement): KeyOnlyView<Boolean> {
        return relations.getOrPut(element) {
            KeyOnlyView(Symbol.of(element.name, relationArityOf(element)))
        }
    }

    fun functionViewOf(
        feature: FeatureDeclaration,
        kind: Kind,
    ): FunctionView<Any> {
        return functions.getOrPut(feature) {
            LinkedHashMap()
        }.getOrPut(kind) {
            @Suppress("UNCHECKED_CAST")
            val valueType = valueClassOf(kind) as Class<Any>
            FunctionView(Symbol.of("${feature.name}#${kind.name.lowercase()}", holderArityOf(feature), valueType))
        }
    }

    // a bool feature called as a literal holds where its value is true
    fun truthViewOf(feature: FeatureDeclaration): FilteredView<Any> {
        return truths.getOrPut(feature) {
            FilteredView(functionViewOf(feature, Kind.BOOL).symbol, "true") {
                it == true
            }
        }
    }

    private fun holderArityOf(feature: FeatureDeclaration): Int {
        return patternTypes.holderTypes(feature).size
    }

    private fun relationArityOf(element: NamedElement): Int {
        return when (element) {
            is ClassDeclaration -> 1
            is FeatureDeclaration -> holderArityOf(element) + 1
            else -> error("A pattern atom names a class, a feature, or a pattern, not '${element.name}'")
        }
    }

    companion object {

        val concreteKinds = listOf(
            Kind.INT,
            Kind.REAL,
            Kind.BOOL,
            Kind.STRING,
            Kind.ENUM,
        )

        fun valueClassOf(kind: Kind): Class<*> {
            return when (kind) {
                Kind.INT -> BigInteger::class.java
                Kind.REAL -> Double::class.javaObjectType
                Kind.BOOL -> Boolean::class.javaObjectType
                Kind.STRING -> String::class.java
                Kind.ENUM -> EnumLiteral::class.java
                Kind.NODE,
                Kind.ANY,
                -> error("A $kind has no single value class")
            }
        }

    }

}
