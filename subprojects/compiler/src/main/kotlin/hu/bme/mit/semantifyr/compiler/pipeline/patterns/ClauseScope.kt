/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable
import tools.refinery.logic.term.Variable

class ClauseScope(
    val variant: PatternClauseAnalyzer.ClauseVariant,
    private val variables: MutableMap<String, Variable>,
) {

    val namedVariables: Collection<Variable>
        get() = variables.values

    fun variableOf(
        argument: PatternVariable,
        column: PatternType.Kind?,
    ): Variable {
        val name = argument.name
        if (name == PatternClauseAnalyzer.ANONYMOUS) {
            return freshVariable(name, column ?: PatternType.Kind.NODE)
        }
        return variables.getOrPut(name) {
            freshVariable(name, kindOf(name))
        }
    }

    fun kindOf(name: String): PatternType.Kind {
        return variant.kinds().getValue(name)
    }

    fun nameOrNull(variable: Variable): String? {
        return variables.entries.firstOrNull {
            it.value === variable
        }?.key
    }

    fun variableOrPut(
        name: String,
        variable: Variable,
    ): Variable {
        return variables.getOrPut(name) {
            variable
        }
    }

    companion object {
        fun freshVariable(
            name: String,
            kind: PatternType.Kind,
        ): Variable {
            if (kind == PatternType.Kind.NODE) {
                return Variable.of(name)
            }
            return Variable.of(name, RefineryValueConverter.valueClassOf(kind))
        }
    }

}
