/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.clock.ClockBoundChecker
import hu.bme.mit.semantifyr.compiler.pipeline.clock.WitnessTimeScaler
import hu.bme.mit.semantifyr.compiler.pipeline.context.InlinedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationStats
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.optimizers.InlinedPhaseOptimizer
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.passes.PropertyExpressionNormalizationPass
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration

class OxstsInliner @Inject constructor(
    private val inlinedPhaseOptimizer: InlinedPhaseOptimizer,
    private val operationCallInlinerProvider: OperationCallInliner.Factory,
    private val expressionCallInlinerProvider: ExpressionCallInliner.Factory,
    private val transitionCallTraceTransformer: TransitionCallTraceTransformer,
    private val propertyObservationRecorder: PropertyObservationRecorder,
    private val propertyExpressionNormalizationPass: PropertyExpressionNormalizationPass,
    private val clockBoundChecker: ClockBoundChecker,
    private val witnessTimeScaler: WitnessTimeScaler,
    private val castValueChecker: CastValueChecker,
) {

    private val logger by loggerFactory()

    fun inline(instantiatedContext: InstantiatedCompilationContext): InlinedCompilationContext {
        val inlinedOxsts = instantiatedContext.inlinedOxsts
        val instanceTree = instantiatedContext.instanceTree
        val witnessComparisons = witnessTimeScaler.ownComparisons(inlinedOxsts)
        // keyed by the inlined name, which copies of an inlined body share
        val localInstanceDomains = mutableMapOf<String, Set<Instance>>()
        val variableCasts = mutableListOf<VariableCast>()

        logger.debug { "Inlining init transition" }
        val initInlining = inlineOperationCalls(instanceTree.rootInstance, inlinedOxsts.initTransition, localInstanceDomains, variableCasts)

        logger.debug { "Inlining main transition" }
        val mainInlining = inlineOperationCalls(instanceTree.rootInstance, inlinedOxsts.mainTransition, localInstanceDomains, variableCasts)
        val tracedCalls = initInlining.tracedCalls + mainInlining.tracedCalls

        logger.debug { "Inlining property expression" }
        inlineExpressionCalls(instanceTree.rootInstance, inlinedOxsts.property, localInstanceDomains, variableCasts)

        logger.debug { "Recording observed properties" }
        val propertyObservations = propertyObservationRecorder.record(instanceTree.rootInstance, localInstanceDomains, variableCasts)

        clockBoundChecker.check(inlinedOxsts)
        castValueChecker.checkVariableCasts(variableCasts, inlinedOxsts, instanceTree.rootInstance)
        witnessTimeScaler.scale(inlinedOxsts, witnessComparisons)

        logger.debug { "Resetting transition call tracer state" }
        transitionCallTraceTransformer.resetTracers(tracedCalls)

        logger.debug { "Running post-inlining optimizers" }
        val phaseOptimization = inlinedPhaseOptimizer.optimize(instantiatedContext)

        logger.debug { "Finalizing transition call tracer state" }
        val transitionCallTraces = transitionCallTraceTransformer.removeUncalledTracers(tracedCalls, propertyObservations)

        logger.debug { "Normalizing property expression" }
        val normalization = propertyExpressionNormalizationPass.normalize(inlinedOxsts)

        ensureTemporalExpressions(inlinedOxsts)

        return instantiatedContext.inlined(transitionCallTraces, localInstanceDomains, initInlining.optimization + mainInlining.optimization + phaseOptimization + normalization)
    }

    private fun ensureTemporalExpressions(inlinedOxsts: InlinedOxsts) {
        val rootExpression = inlinedOxsts.property.expression
        if (rootExpression !is TemporalOperator) {
            sourceError(
                rootExpression,
                "Property body must have a temporal operator (`AG` or `EF`) at the top level.",
            )
        }

        val incorrectTemporalOperators = inlinedOxsts.eAllOfType<TemporalOperator>().filter {
            it !== rootExpression
        }.toList()

        if (incorrectTemporalOperators.isNotEmpty()) {
            val message = buildString {
                appendLine("There are temporal operators that are not the root of the main prop's expression:")
                for (incorrectTemporalOperator in incorrectTemporalOperators) {
                    appendLine("${SourceLocation.prefixFor(incorrectTemporalOperator)}")
                }
            }
            error(message)
        }
    }

    private fun inlineOperationCalls(
        rootInstance: Instance,
        transition: TransitionDeclaration,
        localInstanceDomains: MutableMap<String, Set<Instance>>,
        variableCasts: MutableList<VariableCast>,
    ): OperationInlining {
        val processor = operationCallInlinerProvider.create(rootInstance, localInstanceDomains, variableCasts)

        val inlinings = transition.branches.map {
            processor.process(it)
        }
        return OperationInlining(
            inlinings.fold(OptimizationStats()) { optimization, inlining ->
                optimization + inlining.optimization
            },
            inlinings.flatMap {
                it.tracedCalls
            },
        )
    }

    private fun inlineExpressionCalls(
        rootInstance: Instance,
        propertyDeclaration: PropertyDeclaration,
        localInstanceDomains: Map<String, Set<Instance>>,
        variableCasts: MutableList<VariableCast>,
    ) {
        val processor = expressionCallInlinerProvider.create(rootInstance, localInstanceDomains, variableCasts)
        processor.process(propertyDeclaration.expression)
    }

}
