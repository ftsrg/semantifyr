/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AggregationOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation
import tools.refinery.logic.dnf.Dnf
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.term.Aggregator
import tools.refinery.logic.term.DataVariable
import tools.refinery.logic.term.ExtremeValueAggregator
import tools.refinery.logic.term.Variable
import tools.refinery.logic.term.real.RealTerms
import java.math.BigInteger

class AggregationCompiler @AssistedInject constructor(
    @param:Assisted private val aggregation: PatternAggregation,
    @param:Assisted private val enclosing: ClauseScope,
    clauseCompilerFactory: ClauseCompiler.Factory,
    patternClauseAnalyzer: PatternClauseAnalyzer,
    private val termCompiler: TermCompiler,
) {

    private val scope = ClauseScope(enclosing.variant, LinkedHashMap())

    private val clauseCompiler = clauseCompilerFactory.create(scope)

    private val sharedVariables = patternClauseAnalyzer.sharedVariablesOf(aggregation)

    private val enclosingVariables = HashMap<Variable, Variable>()

    fun compile(literals: MutableList<Literal>): CompiledTerm {
        val atom = aggregation.atom
        val arguments = clauseCompiler.argumentsOf(atom)
        val aggregated = clauseCompiler.constraintOf(atom)
        if (aggregation.op == AggregationOp.COUNT) {
            val counted = aggregated.count(
                arguments.map {
                    enclosingVariableOf(it)
                },
            )
            return CompiledTerm(CountToIntegerTerm(counted), PatternType.Kind.INT)
        }
        val innerLiterals = mutableListOf<Literal>(aggregated.call(CallPolarity.POSITIVE, arguments))
        val value = termCompiler.compile(aggregation.value, scope, innerLiterals)
        val innerParameters = (arguments + scope.namedVariables).distinct()
        val outerParameters = innerParameters.map {
            enclosingVariableOf(it)
        }
        val output = Variable.of("value", RefineryValueConverter.valueClassOf(value.kind))
        val values = Dnf.builder(aggregation.op.literal)
            .parameters(innerParameters + output)
            .clause(innerLiterals + output.assign(value.untypedTerm()))
            .build()
        if (aggregation.op != AggregationOp.SUM) {
            literals += someValueOf(values, innerParameters, outerParameters, output)
        }
        val result = Variable.of("aggregated", RefineryValueConverter.valueClassOf(value.kind))
        return CompiledTerm(values.aggregateBy(result, aggregatorOf(value.kind), outerParameters + result), value.kind)
    }

    private fun someValueOf(
        values: Dnf,
        innerParameters: List<Variable>,
        outerParameters: List<Variable>,
        output: DataVariable<*>,
    ): Literal {
        val witnesses = innerParameters.mapIndexed { index, variable ->
            if (scope.patternVariableOrNull(variable) in sharedVariables) {
                outerParameters[index]
            } else {
                variable.renew()
            }
        }
        return values.call(CallPolarity.POSITIVE, witnesses + Variable.of("witness", output.type))
    }

    private fun enclosingVariableOf(variable: Variable): Variable {
        return enclosingVariables.getOrPut(variable) {
            val patternVariable = scope.patternVariableOrNull(variable)
            if (patternVariable != null && patternVariable in sharedVariables) {
                enclosing.variableOrPut(patternVariable, variable)
            } else {
                variable.renew()
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun aggregatorOf(kind: PatternType.Kind): Aggregator<Any, Any> {
        val aggregator = when (aggregation.op) {
            AggregationOp.SUM -> {
                if (kind == PatternType.Kind.INT) {
                    IntegerSumAggregator
                } else {
                    RealTerms.REAL_SUM
                }
            }
            AggregationOp.MIN -> extremeOf(kind, greatest = false)
            AggregationOp.MAX -> extremeOf(kind, greatest = true)
            AggregationOp.COUNT -> error("A count aggregates no value")
        }
        return aggregator as Aggregator<Any, Any>
    }

    private fun extremeOf(
        kind: PatternType.Kind,
        greatest: Boolean,
    ): Aggregator<*, *> {
        if (kind == PatternType.Kind.INT) {
            val order = if (greatest) {
                Comparator.reverseOrder<BigInteger>()
            } else {
                Comparator.naturalOrder()
            }
            return ExtremeValueAggregator(BigInteger::class.java, BigInteger.ZERO, order)
        }
        return if (greatest) {
            RealTerms.REAL_MAX
        } else {
            RealTerms.REAL_MIN
        }
    }

    interface Factory {
        fun create(
            aggregation: PatternAggregation,
            enclosing: ClauseScope,
        ): AggregationCompiler
    }

}
