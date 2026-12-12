/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

class RefinerySymbolProviderTest : PatternEvaluationTestBase() {

    @Inject
    private lateinit var patternTypeResolver: PatternTypeResolver

    private val model = """
        package patterns::symbols

        class Cell {
            refers next: Cell[0..1]
            refers content: any
            refers open: bool = true
        }

        global containment spare: Cell
        global reference limit: int = 3

        class Case
    """.trimIndent()

    @Test
    fun `a declaration has one view of each kind, and its truth view reads its boolean values`() {
        val symbols = parse(model, "symbols.semantifyr")
        val cell = symbols.classNamed("Cell")
        val provider = RefinerySymbolProvider(patternTypeResolver)

        assertThat(provider.classViewOf(cell)).isSameAs(provider.classViewOf(cell))
        assertThat(provider.linkViewOf(cell.featureNamed("next"))).isSameAs(provider.linkViewOf(cell.featureNamed("next")))
        assertThat(provider.valueViewOf(cell.featureNamed("open"), PatternType.Kind.BOOL)).isSameAs(provider.valueViewOf(cell.featureNamed("open"), PatternType.Kind.BOOL))
        assertThat(provider.truthViewOf(cell.featureNamed("open")).symbol).isSameAs(provider.valueViewOf(cell.featureNamed("open"), PatternType.Kind.BOOL).symbol)
        assertThat(provider.symbols).hasSize(3)
    }

    @Test
    fun `a feature's symbol is keyed by its holder and, for a link, by the instance it holds`() {
        val symbols = parse(model, "symbols.semantifyr")
        val cell = symbols.classNamed("Cell")
        val provider = RefinerySymbolProvider(patternTypeResolver)

        val arities = listOf(
            provider.linkViewOf(cell.featureNamed("next")),
            provider.linkViewOf(symbols.featureNamed("spare")),
            provider.valueViewOf(cell.featureNamed("open"), PatternType.Kind.BOOL),
            provider.valueViewOf(symbols.featureNamed("limit"), PatternType.Kind.INT),
        ).map {
            it.symbol.arity()
        }

        assertThat(arities).containsExactly(2, 1, 1, 0)
    }

    @Test
    fun `each kind of value of an any-typed feature has its own symbol of that kind's class`() {
        val symbols = parse(model, "symbols.semantifyr")
        val content = symbols.classNamed("Cell").featureNamed("content")
        val provider = RefinerySymbolProvider(patternTypeResolver)

        val integers = provider.valueViewOf(content, PatternType.Kind.INT).symbol
        val strings = provider.valueViewOf(content, PatternType.Kind.STRING).symbol

        assertThat(integers).isNotSameAs(strings)
        assertThat(integers.valueType()).isEqualTo(BigInteger::class.java)
        assertThat(strings.valueType()).isEqualTo(String::class.java)
    }

}
