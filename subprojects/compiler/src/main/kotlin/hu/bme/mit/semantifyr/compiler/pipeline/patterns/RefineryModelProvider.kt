/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.utils.checkInterrupted
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import tools.refinery.store.model.ModelStore
import tools.refinery.store.query.interpreter.QueryInterpreterAdapter
import kotlin.time.measureTimedValue

@CompilationScoped
class RefineryModelProvider @Inject constructor(
    private val patternCollector: PatternCollector,
    private val patternCompiler: PatternCompiler,
    private val refinerySymbolProvider: RefinerySymbolProvider,
    private val refineryModelInitializer: RefineryModelInitializer,
) {

    private val logger by loggerFactory()

    private val models = mutableMapOf<InstanceTree, RefineryModel?>()

    private var creating = false

    fun getModel(instanceTree: InstanceTree): RefineryModel {
        return checkNotNull(getModelOrNull(instanceTree)) {
            "This compilation evaluates no pattern"
        }
    }

    fun getModelOrNull(instanceTree: InstanceTree): RefineryModel? {
        if (instanceTree in models) {
            return models[instanceTree]
        }
        if (creating) {
            val feature = checkNotNull(refineryModelInitializer.featureBeingFilled)
            sourceError(feature, "'${feature.name}' is read by a pattern, so its value cannot depend on a pattern")
        }
        val evaluablePatterns = patternCollector.evaluablePatterns(instanceTree)
        if (evaluablePatterns.isEmpty()) {
            models[instanceTree] = null
            return null
        }
        creating = true
        try {
            return createModel(instanceTree, evaluablePatterns).also {
                models[instanceTree] = it
            }
        } finally {
            creating = false
        }
    }

    private fun createModel(
        instanceTree: InstanceTree,
        evaluablePatterns: Set<PatternDefinition>,
    ): RefineryModel {
        val (model, duration) = measureTimedValue {
            val compiledPatterns = evaluablePatterns.associateWith {
                patternCompiler.compilePattern(it)
            }
            val modelStore = ModelStore.builder()
                .symbols(
                    refinerySymbolProvider.symbols + compiledPatterns.values.flatMap {
                        it.requestSymbols
                    },
                )
                .with(
                    QueryInterpreterAdapter.builder().queries(
                        compiledPatterns.values.map {
                            it.query
                        },
                    ),
                )
                .cancellationToken {
                    checkInterrupted()
                }
                .build()
            RefineryModel(instanceTree, modelStore.createEmptyModel(), compiledPatterns).also {
                refineryModelInitializer.initialize(it)
            }
        }
        logger.debug { "Created the Refinery model in $duration" }
        return model
    }

}
