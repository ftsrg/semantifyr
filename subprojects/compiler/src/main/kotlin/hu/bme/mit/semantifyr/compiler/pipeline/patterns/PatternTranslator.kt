/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternCount
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternEquality
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternLiteral
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable
import tools.refinery.logic.Constraint
import tools.refinery.logic.dnf.Query
import tools.refinery.logic.dnf.RelationalQuery
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.literal.Literals
import tools.refinery.logic.term.NodeVariable
import tools.refinery.logic.term.Term
import tools.refinery.logic.term.Variable
import tools.refinery.logic.term.int_.IntTerms

// the clauses translate the same wherever they are declared: a pattern names its parameters, another declaration may supply them
class PatternTranslator(
    private val symbols: InstanceModelSymbols,
) {

    private class QueryParameter(
        val name: String,
        val type: ClassDeclaration?,
    )

    private val queries = LinkedHashMap<PatternDeclaration, RelationalQuery>()
    private val inProgress = mutableSetOf<PatternDeclaration>()
    private val transitiveClosures = LinkedHashMap<Constraint, RelationalQuery>()

    val translatedQueries: Collection<RelationalQuery>
        get() = queries.values + transitiveClosures.values

    val translatedPatterns: Map<PatternDeclaration, RelationalQuery>
        get() = queries

    fun translate(pattern: PatternDeclaration): RelationalQuery {
        val translated = queries[pattern]
        if (translated != null) {
            return translated
        }
        if (!inProgress.add(pattern)) {
            error("Pattern '${pattern.name}' calls itself")
        }

        val parameters = pattern.parameters.map {
            QueryParameter(it.name, it.typeSpecification?.domain as ClassDeclaration?)
        }
        val query = translate(pattern.name, parameters, pattern.bodies)

        inProgress -= pattern
        queries[pattern] = query
        return query
    }

    private fun translate(
        name: String,
        parameters: List<QueryParameter>,
        clauses: List<Conjunction>,
    ): RelationalQuery {
        val parameterVariables = parameters.associate {
            it.name to Variable.of(it.name)
        }
        val builder = Query.builder(name).parameters(parameterVariables.values.toList())
        for (clause in clauses) {
            val variables = parameterVariables.toMutableMap()
            val literals = mutableListOf<Literal>()
            for (parameter in parameters) {
                if (parameter.type != null) {
                    literals += symbols.viewOf(parameter.type).call(variables.getValue(parameter.name))
                }
            }
            for (literal in clause.literals) {
                literals += translateLiteral(literal, variables)
            }
            builder.clause(literals)
        }
        return builder.build()
    }

    private fun translateLiteral(
        literal: PatternLiteral,
        variables: MutableMap<String, NodeVariable>,
    ): Literal {
        return when (literal) {
            is PatternAtom -> translateAtom(literal, variables)
            is PatternEquality -> translateEquality(literal, variables)
            is PatternCount -> translateCount(literal, variables)
            else -> error("Unknown pattern literal ${literal.eClass().name}")
        }
    }

    private fun translateAtom(
        atom: PatternAtom,
        variables: MutableMap<String, NodeVariable>,
    ): Literal {
        val constraint = constraintOf(atom.symbol)
        val arguments = atom.arguments.map {
            variableOf(it, variables)
        }

        if (atom.isTransitiveClosure && atom.isNegated) {
            // Refinery cannot negate a transitive call, so the closure becomes a query of its own
            return transitiveClosureOf(constraint).call(CallPolarity.NEGATIVE, arguments)
        }
        if (atom.isTransitiveClosure) {
            return constraint.call(CallPolarity.TRANSITIVE, arguments)
        }
        if (atom.isNegated) {
            return constraint.call(CallPolarity.NEGATIVE, arguments)
        }
        return constraint.call(CallPolarity.POSITIVE, arguments)
    }

    private fun translateEquality(
        equality: PatternEquality,
        variables: MutableMap<String, NodeVariable>,
    ): Literal {
        val left = variableOf(equality.left, variables)
        val right = variableOf(equality.right, variables)
        if (equality.isNegated) {
            return left.notEquivalent(right)
        }
        return left.isEquivalent(right)
    }

    private fun translateCount(
        count: PatternCount,
        variables: MutableMap<String, NodeVariable>,
    ): Literal {
        val counted = if (count.atom.isTransitiveClosure) {
            transitiveClosureOf(constraintOf(count.atom.symbol)).dnf
        } else {
            constraintOf(count.atom.symbol)
        }
        val arguments = count.atom.arguments.map {
            variableOf(it, variables)
        }
        return Literals.check(compare(count.op, counted.count(arguments), IntTerms.constant(count.bound)))
    }

    private fun compare(
        op: ComparisonOp,
        left: Term<Int>,
        right: Term<Int>,
    ): Term<Boolean> {
        return when (op) {
            ComparisonOp.LESS -> IntTerms.less(left, right)
            ComparisonOp.LESS_EQ -> IntTerms.lessEq(left, right)
            ComparisonOp.GREATER -> IntTerms.greater(left, right)
            ComparisonOp.GREATER_EQ -> IntTerms.greaterEq(left, right)
            ComparisonOp.EQ -> IntTerms.eq(left, right)
            ComparisonOp.NOT_EQ -> IntTerms.notEq(left, right)
        }
    }

    private fun constraintOf(symbol: NamedElement): Constraint {
        return when (symbol) {
            is PatternDeclaration -> translate(symbol).dnf
            is ClassDeclaration -> symbols.viewOf(symbol)
            is FeatureDeclaration -> symbols.viewOf(symbol)
            else -> error("A pattern names a class, a feature, or a pattern, not '${symbol.name}'")
        }
    }

    private fun transitiveClosureOf(constraint: Constraint): RelationalQuery {
        return transitiveClosures.getOrPut(constraint) {
            val source = Variable.of("source")
            val target = Variable.of("target")
            Query.builder("${constraint.name()}+")
                .parameters(source, target)
                .clause(constraint.call(CallPolarity.TRANSITIVE, source, target))
                .build()
        }
    }

    // every '_' is a variable of its own
    private fun variableOf(
        variable: PatternVariable,
        variables: MutableMap<String, NodeVariable>,
    ): NodeVariable {
        if (variable.variable == "_") {
            return Variable.of("_")
        }
        return variables.getOrPut(variable.variable) {
            Variable.of(variable.variable)
        }
    }

}
