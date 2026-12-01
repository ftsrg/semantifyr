/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternValueTypes
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable
import tools.refinery.logic.Constraint
import tools.refinery.logic.dnf.Query
import tools.refinery.logic.dnf.RelationalQuery
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.literal.Literals
import tools.refinery.logic.term.Aggregator
import tools.refinery.logic.term.NodeVariable
import tools.refinery.logic.term.Term
import tools.refinery.logic.term.Variable
import tools.refinery.logic.term.comparable.EqTerm
import tools.refinery.logic.term.comparable.NotEqTerm
import tools.refinery.logic.term.int_.IntTerms
import tools.refinery.logic.term.real.RealTerms

// the clauses translate the same wherever they are declared: a pattern names its parameters, another declaration may supply them
class PatternTranslator(
    private val symbols: InstanceModelSymbols,
) {

    private class QueryParameter(
        val name: String,
        val type: ClassDeclaration?,
    )

    // a value inside a term, of one of the kinds a data feature holds
    private class TypedTerm(
        val term: Term<*>,
        val kind: PatternValueTypes.Kind,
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
                    literals += symbols.relationViewOf(parameter.type).call(variables.getValue(parameter.name))
                }
            }
            for (literal in clause.literals) {
                literals += translateLiteral(literal, variables, literals)
            }
            builder.clause(literals)
        }
        return builder.build()
    }

    // a term may add the calls that read its data features to the clause's literals
    private fun translateLiteral(
        literal: PatternExpression,
        variables: MutableMap<String, NodeVariable>,
        literals: MutableList<Literal>,
    ): Literal {
        return when (literal) {
            is PatternAtom -> translateAtom(literal, variables)
            is PatternComparison -> translateComparison(literal, variables, literals)
            else -> error("A pattern literal is a call or a comparison, not ${literal.eClass().name}")
        }
    }

    private fun translateAtom(
        atom: PatternAtom,
        variables: MutableMap<String, NodeVariable>,
    ): Literal {
        val constraint = relationOf(atom.symbol)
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

    private fun translateComparison(
        comparison: PatternComparison,
        variables: MutableMap<String, NodeVariable>,
        literals: MutableList<Literal>,
    ): Literal {
        val left = comparison.left
        val right = comparison.right
        if (left is PatternVariable && right is PatternVariable) {
            return compareInstances(comparison.op, variableOf(left, variables), variableOf(right, variables))
        }
        val leftTerm = translateTerm(left, variables, literals)
        val rightTerm = translateTerm(right, variables, literals)
        return Literals.check(compareValues(comparison.op, leftTerm, rightTerm))
    }

    private fun compareInstances(
        op: ComparisonOp,
        left: NodeVariable,
        right: NodeVariable,
    ): Literal {
        return when (op) {
            ComparisonOp.EQ -> left.isEquivalent(right)
            ComparisonOp.NOT_EQ -> left.notEquivalent(right)
            else -> error("Instances are compared with '==' and '!=' only")
        }
    }

    private fun translateTerm(
        expression: PatternExpression,
        variables: MutableMap<String, NodeVariable>,
        literals: MutableList<Literal>,
    ): TypedTerm {
        return when (expression) {
            is PatternConstant -> TypedTerm(IntTerms.constant(expression.value), PatternValueTypes.Kind.INT)
            is PatternAtom -> readValue(expression, variables, literals)
            is PatternArithmetic -> translateArithmetic(expression, variables, literals)
            is PatternAggregation -> translateAggregation(expression, variables)
            else -> error("A pattern term is a constant, a data feature, arithmetic or an aggregation, not ${expression.eClass().name}")
        }
    }

    // the value of a data feature is a function of its holder, absent when the feature holds nothing
    private fun readValue(
        atom: PatternAtom,
        variables: MutableMap<String, NodeVariable>,
        literals: MutableList<Literal>,
    ): TypedTerm {
        val feature = atom.symbol as FeatureDeclaration
        val kind = symbols.kindOf(feature)
        val value = Variable.of(feature.name, InstanceModelSymbols.valueClassOf(kind))
        val arguments = atom.arguments.map {
            variableOf(it, variables)
        }
        literals += symbols.functionViewOf(feature).call(CallPolarity.POSITIVE, arguments + value)
        return TypedTerm(value, kind)
    }

    private fun translateArithmetic(
        arithmetic: PatternArithmetic,
        variables: MutableMap<String, NodeVariable>,
        literals: MutableList<Literal>,
    ): TypedTerm {
        val left = translateTerm(arithmetic.left, variables, literals)
        val right = translateTerm(arithmetic.right, variables, literals)
        if (left.kind == PatternValueTypes.Kind.INT && right.kind == PatternValueTypes.Kind.INT) {
            val term = when (arithmetic.op) {
                ArithmeticOp.ADD -> IntTerms.add(asInt(left), asInt(right))
                ArithmeticOp.SUB -> IntTerms.sub(asInt(left), asInt(right))
                ArithmeticOp.MUL -> IntTerms.mul(asInt(left), asInt(right))
                ArithmeticOp.DIV -> IntTerms.div(asInt(left), asInt(right))
            }
            return TypedTerm(term, PatternValueTypes.Kind.INT)
        }
        val term = when (arithmetic.op) {
            ArithmeticOp.ADD -> RealTerms.add(asReal(left), asReal(right))
            ArithmeticOp.SUB -> RealTerms.sub(asReal(left), asReal(right))
            ArithmeticOp.MUL -> RealTerms.mul(asReal(left), asReal(right))
            ArithmeticOp.DIV -> RealTerms.div(asReal(left), asReal(right))
        }
        return TypedTerm(term, PatternValueTypes.Kind.REAL)
    }

    private fun translateAggregation(
        aggregation: PatternAggregation,
        variables: MutableMap<String, NodeVariable>,
    ): TypedTerm {
        val atom = aggregation.atom
        if (aggregation.aggregator == PatternAggregator.COUNT) {
            val arguments = atom.arguments.map {
                variableOf(it, variables)
            }
            return TypedTerm(countedOf(atom).count(arguments), PatternValueTypes.Kind.INT)
        }

        // the aggregated values are those of a functional query over the call's variables
        val innerVariables = LinkedHashMap<String, NodeVariable>()
        val innerArguments = atom.arguments.map {
            variableOf(it, innerVariables)
        }
        val innerLiterals = mutableListOf<Literal>(countedOf(atom).call(CallPolarity.POSITIVE, innerArguments))
        val value = translateTerm(aggregation.value, innerVariables, innerLiterals)

        @Suppress("UNCHECKED_CAST")
        val output = Variable.of("value", InstanceModelSymbols.valueClassOf(value.kind) as Class<Any>)
        @Suppress("UNCHECKED_CAST")
        innerLiterals += output.assign(value.term as Term<Any>)
        val valuesQuery = Query.builder("${atom.symbol.name}#${aggregation.aggregator.literal}")
            .parameters(innerVariables.values.toList())
            .output(output)
            .clause(innerLiterals)
            .build()
        val outerArguments = innerVariables.keys.map {
            variables.getOrPut(it) {
                Variable.of(it)
            }
        }
        return TypedTerm(valuesQuery.aggregate(aggregatorOf(aggregation.aggregator, value.kind), outerArguments), value.kind)
    }

    private fun countedOf(atom: PatternAtom): Constraint {
        if (atom.isTransitiveClosure) {
            return transitiveClosureOf(relationOf(atom.symbol)).dnf
        }
        return relationOf(atom.symbol)
    }

    @Suppress("UNCHECKED_CAST")
    private fun aggregatorOf(
        aggregator: PatternAggregator,
        kind: PatternValueTypes.Kind,
    ): Aggregator<Any, Any> {
        val typed = if (kind == PatternValueTypes.Kind.INT) {
            when (aggregator) {
                PatternAggregator.SUM -> IntTerms.INT_SUM
                PatternAggregator.MIN -> IntTerms.INT_MIN
                PatternAggregator.MAX -> IntTerms.INT_MAX
                PatternAggregator.COUNT -> error("A count aggregates no value")
            }
        } else {
            when (aggregator) {
                PatternAggregator.SUM -> RealTerms.REAL_SUM
                PatternAggregator.MIN -> RealTerms.REAL_MIN
                PatternAggregator.MAX -> RealTerms.REAL_MAX
                PatternAggregator.COUNT -> error("A count aggregates no value")
            }
        }
        return typed as Aggregator<Any, Any>
    }

    @Suppress("UNCHECKED_CAST")
    private fun compareValues(
        op: ComparisonOp,
        left: TypedTerm,
        right: TypedTerm,
    ): Term<Boolean> {
        if (left.kind == PatternValueTypes.Kind.INT && right.kind == PatternValueTypes.Kind.INT) {
            return when (op) {
                ComparisonOp.LESS -> IntTerms.less(asInt(left), asInt(right))
                ComparisonOp.LESS_EQ -> IntTerms.lessEq(asInt(left), asInt(right))
                ComparisonOp.GREATER -> IntTerms.greater(asInt(left), asInt(right))
                ComparisonOp.GREATER_EQ -> IntTerms.greaterEq(asInt(left), asInt(right))
                ComparisonOp.EQ -> IntTerms.eq(asInt(left), asInt(right))
                ComparisonOp.NOT_EQ -> IntTerms.notEq(asInt(left), asInt(right))
            }
        }
        if (isNumeric(left.kind) && isNumeric(right.kind)) {
            return when (op) {
                ComparisonOp.LESS -> RealTerms.less(asReal(left), asReal(right))
                ComparisonOp.LESS_EQ -> RealTerms.lessEq(asReal(left), asReal(right))
                ComparisonOp.GREATER -> RealTerms.greater(asReal(left), asReal(right))
                ComparisonOp.GREATER_EQ -> RealTerms.greaterEq(asReal(left), asReal(right))
                ComparisonOp.EQ -> RealTerms.eq(asReal(left), asReal(right))
                ComparisonOp.NOT_EQ -> RealTerms.notEq(asReal(left), asReal(right))
            }
        }
        val valueClass = InstanceModelSymbols.valueClassOf(left.kind) as Class<Any>
        return when (op) {
            ComparisonOp.EQ -> EqTerm(valueClass, left.term as Term<Any>, right.term as Term<Any>)
            ComparisonOp.NOT_EQ -> NotEqTerm(valueClass, left.term as Term<Any>, right.term as Term<Any>)
            else -> error("Only numbers are ordered")
        }
    }

    private fun isNumeric(kind: PatternValueTypes.Kind): Boolean {
        return kind == PatternValueTypes.Kind.INT || kind == PatternValueTypes.Kind.REAL
    }

    @Suppress("UNCHECKED_CAST")
    private fun asInt(typed: TypedTerm): Term<Int> {
        return typed.term as Term<Int>
    }

    @Suppress("UNCHECKED_CAST")
    private fun asReal(typed: TypedTerm): Term<Double> {
        if (typed.kind == PatternValueTypes.Kind.INT) {
            return RealTerms.asReal(typed.term as Term<Int>)
        }
        return typed.term as Term<Double>
    }

    // a bool data feature called as a literal is a relation of the holders whose value is true
    private fun relationOf(symbol: NamedElement): Constraint {
        return when (symbol) {
            is PatternDeclaration -> translate(symbol).dnf
            is ClassDeclaration -> symbols.relationViewOf(symbol)
            is FeatureDeclaration -> {
                if (OxstsUtils.isDataFeature(symbol)) {
                    symbols.truthViewOf(symbol)
                } else {
                    symbols.relationViewOf(symbol)
                }
            }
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
