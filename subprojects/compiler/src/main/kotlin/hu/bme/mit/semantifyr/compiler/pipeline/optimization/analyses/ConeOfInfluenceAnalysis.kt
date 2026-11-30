/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.context.EvaluableCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.expression.MetaCompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.evaluateTyped
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.TransitionCallTraceTransformer
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.Analysis
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.variableReadExpressions
import hu.bme.mit.semantifyr.compiler.pipeline.utils.variableWrites
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.MetaConstantExpressionEvaluator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AbstractForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssumptionOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

data class ConeOfInfluenceInfo(
    val relevantVariables: Set<VariableDeclaration>,
    val relevantAssignments: Set<Operation>,
) {

    fun isRelevant(variable: VariableDeclaration): Boolean {
        return variable in relevantVariables
    }

    fun isRelevant(operation: Operation): Boolean {
        return operation in relevantAssignments
    }

}

class ConeOfInfluenceAnalysis @Inject constructor(
    private val metaCompileTimeExpressionEvaluatorProvider: MetaCompileTimeExpressionEvaluatorProvider,
    private val transitionCallTraceTransformer: TransitionCallTraceTransformer,
) : Analysis<ConeOfInfluenceInfo> {

    override fun compute(input: EvaluableCompilationContext): ConeOfInfluenceInfo {
        val evaluator = metaCompileTimeExpressionEvaluatorProvider.getEvaluator(input.rootInstance)
        return ConeOfInfluenceComputation(input.inlinedOxsts, evaluator, transitionCallTraceTransformer.traceMap().observedVariables).compute()
    }

}

class ConeOfInfluenceComputation(
    private val inlinedOxsts: InlinedOxsts,
    private val evaluator: MetaConstantExpressionEvaluator,
    private val observedVariables: Set<VariableDeclaration>,
) {

    private val variableWrites = inlinedOxsts.variableWrites(evaluator)

    fun compute(): ConeOfInfluenceInfo {
        val relevantVariables = closure(seedVariables()) {
            dependenciesOf(it)
        }
        val relevantAssignments = relevantVariables.flatMapTo(mutableSetOf()) {
            variableWrites[it].orEmpty()
        }

        return ConeOfInfluenceInfo(
            relevantVariables = relevantVariables,
            relevantAssignments = relevantAssignments,
        )
    }

    private fun seedVariables(): Set<VariableDeclaration> {
        val assumptionVariables = inlinedOxsts.eAllOfType<AssumptionOperation>().flatMap {
            variablesReadsIn(it.expression) + guardVariablesFor(it)
        }

        return variablesReadsIn(inlinedOxsts.property.expression) + observedVariables + assumptionVariables
    }

    private fun dependenciesOf(variable: VariableDeclaration): Set<VariableDeclaration> {
        val initializerReads = variable.expression?.let {
            variablesReadsIn(it)
        }.orEmpty()
        val writeDependencies = variableWrites[variable].orEmpty().flatMap {
            readsOf(it) + guardVariablesFor(it)
        }

        return initializerReads + writeDependencies
    }

    private fun readsOf(write: Operation): Set<VariableDeclaration> {
        return when (write) {
            is AssignmentOperation -> variablesReadsIn(write.expression)
            is HavocOperation -> emptySet()
            else -> error("Unexpected write operation: ${write::class.simpleName}")
        }
    }

    private fun <T> closure(seeds: Set<T>, next: (T) -> Iterable<T>): Set<T> {
        val visited = seeds.toMutableSet()
        val worklist = ArrayDeque(visited)

        while (worklist.isNotEmpty()) {
            for (successor in next(worklist.removeFirst())) {
                if (visited.add(successor)) {
                    worklist.addLast(successor)
                }
            }
        }

        return visited
    }

    private fun variablesReadsIn(expression: Expression): Set<VariableDeclaration> {
        return expression.variableReadExpressions(evaluator).mapTo(mutableSetOf()) {
            evaluator.evaluateTyped(VariableDeclaration::class.java, it)
        }
    }

    private fun guardVariablesFor(operation: Operation): Set<VariableDeclaration> {
        val result = mutableSetOf<VariableDeclaration>()

        var current = operation.eContainer()
        while (current != null) {
            when (current) {
                is IfOperation -> result += variablesReadsIn(current.guard)
                is AssumptionOperation -> result += variablesReadsIn(current.expression)
                is AbstractForOperation -> result += variablesReadsIn(current.rangeExpression)
            }
            current = current.eContainer()
        }

        return result
    }

}
