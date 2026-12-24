/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.CompilationArtifactManager
import hu.bme.mit.semantifyr.compiler.pipeline.context.CreatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.context.ModelSize
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.flattening.OxstsFlattener
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.OxstsInliner
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.OxstsInstantiator
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.OxstsPatternChecker
import hu.bme.mit.semantifyr.compiler.pipeline.utils.checkInterrupted
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import kotlin.time.TimeSource.Monotonic.ValueTimeMark
import kotlin.time.TimeSource.Monotonic.markNow

class CompilationPipeline @Inject constructor(
    private val oxstsInstantiator: OxstsInstantiator,
    private val oxstsPatternChecker: OxstsPatternChecker,
    private val oxstsInliner: OxstsInliner,
    private val oxstsFlattener: OxstsFlattener,
    private val compilationArtifactManager: CompilationArtifactManager,
    private val modelSizeCounter: ModelSizeCounter,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val compilationInstrumenter: CompilationInstrumenter,
) {

    private val logger by loggerFactory()

    fun compileFlattened(
        inlinedOxsts: InlinedOxsts,
        inputSize: ModelSize,
        createMark: ValueTimeMark,
    ): FlattenedCompilationContext {
        val instantiationStart = markNow()
        val createDuration = instantiationStart - createMark
        logger.debug { "Starting compilation of '${inlinedOxsts.classDeclaration.name}', created in $createDuration" }

        checkInterrupted()
        logger.debug { "Phase: instantiation" }
        val instantiatedContext = oxstsInstantiator.instantiate(CreatedCompilationContext(inlinedOxsts))
        compilationArtifactManager.commitInstantiated()
        val patternsStart = markNow()
        val instantiationDuration = patternsStart - instantiationStart
        logger.debug { "Phase: instantiation done in $instantiationDuration" }

        checkInterrupted()
        logger.debug { "Phase: patterns" }
        oxstsPatternChecker.check(instantiatedContext)
        compilationInstrumenter.instantiated(instantiatedContext, compileTimeExpressionEvaluatorProvider)
        val inliningStart = markNow()
        val patternsDuration = inliningStart - patternsStart
        logger.debug { "Phase: patterns done in $patternsDuration" }

        checkInterrupted()
        logger.debug { "Phase: inlining" }
        val inlinedContext = oxstsInliner.inline(instantiatedContext)
        compilationArtifactManager.commitInlined()
        val inliningDuration = inliningStart.elapsedNow()
        logger.debug { "Phase: inlining done in $inliningDuration" }

        val inlinedSize = modelSizeCounter.count(inlinedContext)

        checkInterrupted()
        val flatteningStart = markNow()
        logger.debug { "Phase: flattening" }
        val flattenedContext = oxstsFlattener.flatten(inlinedContext)
        val flattenedModelPath = compilationArtifactManager.commitFlattened()
        val flatteningDuration = flatteningStart.elapsedNow()
        logger.debug { "Phase: flattening done in $flatteningDuration" }

        val compilationMetrics = flattenedContext.compilationMetrics.copy(
            createDuration = createDuration,
            instantiationDuration = instantiationDuration,
            patternsDuration = patternsDuration,
            inliningDuration = inliningDuration,
            flatteningDuration = flatteningDuration,
            inputSize = inputSize,
            inlinedSize = inlinedSize,
            flattenedSize = modelSizeCounter.count(flattenedContext.inlinedOxsts),
        )
        compilationInstrumenter.compiled()
        logger.info { "Compiled '${inlinedOxsts.classDeclaration.name}' in ${compilationMetrics.unfoldingDuration}" }

        return FlattenedCompilationContext(
            inlinedOxsts = flattenedContext.inlinedOxsts,
            rootInstance = flattenedContext.rootInstance,
            transitionCallTraces = flattenedContext.transitionCallTraces,
            flatteningInfo = flattenedContext.flatteningInfo,
            compilationMetrics = compilationMetrics,
            flattenedModelPath = flattenedModelPath,
        )
    }

}
