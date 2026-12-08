/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

class ClauseScopeTest {

    @Test
    fun `a name stands for one variable in a clause, and every anonymous variable is fresh`() {
        val scope = scopeOf(mapOf("node" to PatternType.Kind.NODE))

        val first = scope.variableOf(variableNamed("node"), null)
        val second = scope.variableOf(variableNamed("node"), null)
        val anonymous = scope.variableOf(variableNamed(PatternClauseAnalyzer.ANONYMOUS), null)
        val otherAnonymous = scope.variableOf(variableNamed(PatternClauseAnalyzer.ANONYMOUS), null)

        assertThat(second).isSameAs(first)
        assertThat(otherAnonymous).isNotSameAs(anonymous)
        assertThat(scope.nameOrNull(first)).isEqualTo("node")
        assertThat(scope.nameOrNull(anonymous)).isNull()
    }

    @Test
    fun `a named variable holds the value of its kind in the clause, whatever its column`() {
        val scope = scopeOf(mapOf("size" to PatternType.Kind.INT, "node" to PatternType.Kind.NODE))

        val size = scope.variableOf(variableNamed("size"), PatternType.Kind.REAL)
        val node = scope.variableOf(variableNamed("node"), PatternType.Kind.REAL)

        assertThat(size.tryGetType()).contains(BigInteger::class.java)
        assertThat(node.isNodeVariable).isTrue()
    }

    @Test
    fun `an anonymous variable holds the value of its column, and without one it is a node`() {
        val scope = scopeOf(emptyMap())

        val level = scope.variableOf(variableNamed(PatternClauseAnalyzer.ANONYMOUS), PatternType.Kind.REAL)
        val node = scope.variableOf(variableNamed(PatternClauseAnalyzer.ANONYMOUS), null)

        assertThat(level.tryGetType()).contains(Double::class.javaObjectType)
        assertThat(node.isNodeVariable).isTrue()
    }

    private fun scopeOf(kinds: Map<String, PatternType.Kind>): ClauseScope {
        return ClauseScope(PatternClauseAnalyzer.ClauseVariant(emptyMap(), emptyMap(), kinds, emptyMap()), mutableMapOf())
    }

    private fun variableNamed(name: String): PatternVariable {
        return OxstsFactory.eINSTANCE.createPatternVariable().also {
            it.name = name
        }
    }

}
