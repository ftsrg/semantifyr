/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import tools.refinery.store.query.view.FilteredView
import tools.refinery.store.query.view.FunctionView
import tools.refinery.store.query.view.KeyOnlyView
import tools.refinery.store.representation.AnySymbol
import tools.refinery.store.representation.Symbol

@CompilationScoped
class RefinerySymbolProvider @Inject constructor(
    private val patternTypeResolver: PatternTypeResolver,
) {

    private val classViews = LinkedHashMap<ClassDeclaration, KeyOnlyView<Boolean>>()
    private val linkViews = LinkedHashMap<FeatureDeclaration, KeyOnlyView<Boolean>>()
    private val valueViews = LinkedHashMap<FeatureDeclaration, LinkedHashMap<PatternType.Kind, FunctionView<Any>>>()
    private val truthViews = HashMap<FeatureDeclaration, FilteredView<Any>>()

    val symbols: List<AnySymbol>
        get() = classSymbols.values + linkSymbols.values + valueSymbols.values.flatMap {
            it.values
        }

    val classSymbols: Map<ClassDeclaration, Symbol<Boolean>>
        get() = classViews.mapValues {
            it.value.symbol
        }

    val linkSymbols: Map<FeatureDeclaration, Symbol<Boolean>>
        get() = linkViews.mapValues {
            it.value.symbol
        }

    val valueSymbols: Map<FeatureDeclaration, Map<PatternType.Kind, Symbol<Any>>>
        get() = valueViews.mapValues { (_, views) ->
            views.mapValues {
                it.value.symbol
            }
        }

    fun classViewOf(classDeclaration: ClassDeclaration): KeyOnlyView<Boolean> {
        return classViews.getOrPut(classDeclaration) {
            KeyOnlyView(Symbol.of(classDeclaration.name, 1))
        }
    }

    fun linkViewOf(feature: FeatureDeclaration): KeyOnlyView<Boolean> {
        return linkViews.getOrPut(feature) {
            KeyOnlyView(Symbol.of(feature.name, patternTypeResolver.holderArityOf(feature) + 1))
        }
    }

    fun valueViewOf(
        feature: FeatureDeclaration,
        kind: PatternType.Kind,
    ): FunctionView<Any> {
        return valueViews.getOrPut(feature) {
            LinkedHashMap()
        }.getOrPut(kind) {
            FunctionView(Symbol.of("${feature.name}#${kind.name.lowercase()}", patternTypeResolver.holderArityOf(feature), RefineryValueConverter.valueClassOf(kind)))
        }
    }

    fun truthViewOf(feature: FeatureDeclaration): FilteredView<Any> {
        return truthViews.getOrPut(feature) {
            FilteredView(valueViewOf(feature, PatternType.Kind.BOOL).symbol, "true") {
                it == true
            }
        }
    }

}
