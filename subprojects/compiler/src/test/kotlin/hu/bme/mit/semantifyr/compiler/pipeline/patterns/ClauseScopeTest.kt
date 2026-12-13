/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

class ClauseScopeTest {

    @Test
    fun `a variable stands for one Refinery variable in a clause, and every underscore is fresh`() {
        val node = variableNamed("node")
        val scope = scopeOf(mapOf(node to PatternType.Kind.NODE))

        val first = scope.variableOf(referenceTo(node))
        val second = scope.variableOf(referenceTo(node))
        val anonymous = scope.variableOf(underscore())
        val otherAnonymous = scope.variableOf(underscore())

        assertThat(second).isSameAs(first)
        assertThat(otherAnonymous).isNotSameAs(anonymous)
        assertThat(scope.patternVariableOrNull(first)).isSameAs(node)
        assertThat(scope.patternVariableOrNull(anonymous)).isNull()
    }

    @Test
    fun `a variable holds the value of its kind in the clause, whatever the kind given for an underscore`() {
        val size = variableNamed("size")
        val node = variableNamed("node")
        val scope = scopeOf(mapOf(size to PatternType.Kind.INT, node to PatternType.Kind.NODE))

        val sizeVariable = scope.variableOf(referenceTo(size), PatternType.Kind.REAL)
        val nodeVariable = scope.variableOf(referenceTo(node), PatternType.Kind.REAL)

        assertThat(sizeVariable.tryGetType()).contains(BigInteger::class.java)
        assertThat(nodeVariable.isNodeVariable).isTrue()
    }

    @Test
    fun `an underscore holds the value of the kind given, and without one it is a node`() {
        val scope = scopeOf(emptyMap())

        val level = scope.variableOf(underscore(), PatternType.Kind.REAL)
        val node = scope.variableOf(underscore())

        assertThat(level.tryGetType()).contains(Double::class.javaObjectType)
        assertThat(node.isNodeVariable).isTrue()
    }

    private fun scopeOf(kinds: Map<NamedElement, PatternType.Kind>): ClauseScope {
        return ClauseScope(PatternClauseAnalyzer.ClauseVariant(emptyMap(), emptyMap(), kinds), mutableMapOf())
    }

    private fun variableNamed(name: String): PatternVariable {
        return OxstsFactory.eINSTANCE.createPatternVariable().also {
            it.name = name
        }
    }

    private fun referenceTo(variable: NamedElement): PatternVariableReference {
        return OxstsFactory.eINSTANCE.createPatternVariableReference().also {
            it.variable = variable
        }
    }

    private fun underscore(): PatternVariableReference {
        return OxstsFactory.eINSTANCE.createPatternVariableReference().also {
            it.singletonVariable = variableNamed("_")
            it.variable = it.singletonVariable
        }
    }

}
