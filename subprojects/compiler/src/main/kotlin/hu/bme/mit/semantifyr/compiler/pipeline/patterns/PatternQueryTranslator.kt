/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternEquality
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable
import tools.refinery.logic.Constraint
import tools.refinery.logic.dnf.Query
import tools.refinery.logic.dnf.RelationalQuery
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.term.NodeVariable
import tools.refinery.logic.term.Variable

class PatternQueryTranslator(
    private val symbols: InstanceModelSymbols,
) {

    private val queries = LinkedHashMap<PatternDeclaration, RelationalQuery>()
    private val inProgress = mutableSetOf<PatternDeclaration>()
    private val transitiveClosures = LinkedHashMap<Constraint, RelationalQuery>()

    val allQueries: Collection<RelationalQuery>
        get() = queries.values + transitiveClosures.values

    fun translate(pattern: PatternDeclaration): RelationalQuery {
        val translated = queries[pattern]
        if (translated != null) {
            return translated
        }
        if (!inProgress.add(pattern)) {
            sourceError(pattern, "Pattern '${pattern.name}' calls itself, which only a transitive closure may do")
        }

        val parameters = pattern.parameters.map {
            Variable.of(it.name)
        }
        val builder = Query.builder(pattern.name).parameters(parameters)
        for (body in pattern.bodies) {
            builder.clause(translateBody(pattern, parameters, body))
        }
        val query = builder.build()

        inProgress -= pattern
        queries[pattern] = query
        return query
    }

    private fun translateBody(
        pattern: PatternDeclaration,
        parameters: List<NodeVariable>,
        body: Conjunction,
    ): List<Literal> {
        val variables = mutableMapOf<String, NodeVariable>()
        val literals = mutableListOf<Literal>()
        for ((declaration, variable) in pattern.parameters.zip(parameters)) {
            variables[declaration.name] = variable
            val type = declaration.typeSpecification?.domain
            if (type != null) {
                literals += symbols.viewOf(type).call(variable)
            }
        }
        for (literal in body.literals) {
            literals += when (literal) {
                is PatternAtom -> translateAtom(literal, variables)
                is PatternEquality -> translateEquality(literal, variables)
                else -> sourceError(literal, "Unsupported pattern literal")
            }
        }
        return literals
    }

    private fun translateAtom(
        atom: PatternAtom,
        variables: MutableMap<String, NodeVariable>,
    ): Literal {
        val symbol = atom.symbol
        val constraint = if (symbol is PatternDeclaration) {
            translate(symbol).dnf
        } else {
            symbols.viewOf(symbol)
        }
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

    private fun transitiveClosureOf(constraint: Constraint): RelationalQuery {
        return transitiveClosures.getOrPut(constraint) {
            val builder = Query.builder("${constraint.name()}+")
            val source = builder.parameter("source")
            val target = builder.parameter("target")
            builder.clause(constraint.call(CallPolarity.TRANSITIVE, source, target)).build()
        }
    }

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
