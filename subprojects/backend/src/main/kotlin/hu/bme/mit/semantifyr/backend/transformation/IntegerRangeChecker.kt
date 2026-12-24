/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.transformation

import com.google.inject.Inject
import hu.bme.mit.semantifyr.backend.UnsupportedConstruct
import hu.bme.mit.semantifyr.backend.scopes.VerificationScoped
import hu.bme.mit.semantifyr.compiler.pipeline.context.TraceMap
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses.ConeOfInfluenceComputation
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses.ConeOfInfluenceInfo
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses.IntegerRange
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses.VariableBoundsComputation
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.analyses.VariableBoundsInfo
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.variableReads
import hu.bme.mit.semantifyr.compiler.pipeline.utils.variableWrites
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.MetaConstantExpressionEvaluator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticUnaryOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

@VerificationScoped
class IntegerRangeChecker @Inject constructor(
    private val builtinSymbolResolver: BuiltinSymbolResolver,
    private val havocValueCollector: HavocValueCollector,
) {

    private val bounds = mutableMapOf<InlinedOxsts, VariableBoundsInfo>()

    private fun boundsOf(inlinedOxsts: InlinedOxsts): VariableBoundsInfo {
        return bounds.getOrPut(inlinedOxsts) {
            computeBounds(inlinedOxsts) {
                IntegerRange.UNBOUNDED
            }
        }
    }

    fun rangeOf(variable: VariableDeclaration, inlinedOxsts: InlinedOxsts): IntegerRange? {
        return boundsOf(inlinedOxsts).variableRanges[variable]?.takeIf {
            it.fitsInt()
        }
    }

    fun check(inlinedOxsts: InlinedOxsts, traceMap: TraceMap): List<UnsupportedConstruct> {
        val bounds = boundsOf(inlinedOxsts)
        val cone = coneOf(inlinedOxsts, traceMap)

        val outOfRange = bounds.variableRanges.filter { (variable, range) ->
            cone.isRelevant(variable) && !range.fitsInt()
        }
        val variables = outOfRange.map { (variable, range) ->
            val description = if (range.isBounded) {
                "integer variables beyond the 32-bit range"
            } else {
                "unbounded integer variables"
            }
            UnsupportedConstruct(variable, description)
        }
        return variables + leavingArithmetic(bounds, cone, outOfRange.keys)
    }

    fun checkArithmetic(
        inlinedOxsts: InlinedOxsts,
        traceMap: TraceMap,
        declaredRange: (VariableDeclaration) -> IntegerRange,
    ): List<UnsupportedConstruct> {
        val bounds = computeBounds(inlinedOxsts, declaredRange)
        return leavingArithmetic(bounds, coneOf(inlinedOxsts, traceMap), emptySet())
    }

    // a value outside its declared range would stop the run for an observed property alone; a copy stays in the range of its source
    fun checkObserved(inlinedOxsts: InlinedOxsts, traceMap: TraceMap): List<UnsupportedConstruct> {
        if (traceMap.recordedProperties.isEmpty()) {
            return emptyList()
        }
        val evaluator = MetaConstantExpressionEvaluator()
        val cone = coneOf(inlinedOxsts, traceMap)
        val required = ConeOfInfluenceComputation(inlinedOxsts, evaluator, traceMap.callVariables).compute()
        val writes = inlinedOxsts.variableWrites(evaluator)
        return boundsOf(inlinedOxsts).variableRanges.filter { (variable, range) ->
            !range.fitsInt() && cone.isRelevant(variable) && !required.isRelevant(variable)
        }.keys.filter { variable ->
            writes[variable].orEmpty().any {
                it.eAllOfType<ArithmeticBinaryOperator>().any() || it.eAllOfType<ArithmeticUnaryOperator>().any()
            }
        }.map {
            UnsupportedConstruct(it, "integer variables without a 32-bit bound that only an observed property reads")
        }
    }

    private fun computeBounds(inlinedOxsts: InlinedOxsts, limit: (VariableDeclaration) -> IntegerRange): VariableBoundsInfo {
        return VariableBoundsComputation(
            inlinedOxsts = inlinedOxsts,
            evaluator = MetaConstantExpressionEvaluator(),
            builtinSymbolResolver = builtinSymbolResolver,
            havocRange = {
                val candidates = havocValueCollector.valuesFor(it)
                IntegerRange(candidates.min().toLong(), candidates.max().toLong())
            },
            limit = limit,
        ).compute()
    }

    private fun coneOf(inlinedOxsts: InlinedOxsts, traceMap: TraceMap): ConeOfInfluenceInfo {
        return ConeOfInfluenceComputation(inlinedOxsts, MetaConstantExpressionEvaluator(), traceMap.observedVariables).compute()
    }

    private fun leavingArithmetic(
        bounds: VariableBoundsInfo,
        cone: ConeOfInfluenceInfo,
        refused: Set<VariableDeclaration>,
    ): List<UnsupportedConstruct> {
        val evaluator = MetaConstantExpressionEvaluator()
        return bounds.arithmeticRanges.filterValues {
            !it.fitsInt()
        }.keys.mapNotNull { expression ->
            val reads = expression.variableReads(evaluator).keys
            val relevant = reads.firstOrNull {
                cone.isRelevant(it)
            }
            when {
                reads.any { it in refused } -> null
                reads.isNotEmpty() && relevant == null -> null
                else -> UnsupportedConstruct(relevant ?: expression, "arithmetic that may leave the 32-bit range")
            }
        }
    }

    private fun IntegerRange.fitsInt(): Boolean {
        return isWithin(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong())
    }

}
