/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference
import tools.refinery.logic.term.Variable

class ClauseScope(
    val variant: PatternClauseAnalyzer.ClauseVariant,
    private val variables: MutableMap<NamedElement, Variable>,
) {

    val namedVariables: Collection<Variable>
        get() = variables.values

    fun variableOf(
        reference: PatternVariableReference,
        column: PatternType.Kind?,
    ): Variable {
        val variable = reference.variable
        if (OxstsUtils.isSingleton(reference)) {
            return freshVariable(variable.name, column ?: PatternType.Kind.NODE)
        }
        return variables.getOrPut(variable) {
            freshVariable(variable.name, kindOf(variable))
        }
    }

    fun kindOf(variable: NamedElement): PatternType.Kind {
        return variant.kinds().getValue(variable)
    }

    fun ownerOrNull(variable: Variable): NamedElement? {
        return variables.entries.firstOrNull {
            it.value === variable
        }?.key
    }

    fun variableOrPut(
        owner: NamedElement,
        variable: Variable,
    ): Variable {
        return variables.getOrPut(owner) {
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
