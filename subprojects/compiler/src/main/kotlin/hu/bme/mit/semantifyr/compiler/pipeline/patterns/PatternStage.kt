/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration

// error predicates are the only consumers today, so a helper pattern is evaluated only when one of them calls it
class PatternStage @Inject constructor(
    private val compilationPackages: CompilationPackages,
    private val patternEvaluator: PatternEvaluator,
) {

    private val logger by loggerFactory()

    fun evaluate(context: InstantiatedCompilationContext): PatternEvaluation {
        val errorPredicates = compilationPackages.visiblePackageFiles(context.inlinedOxsts.classDeclaration).flatMap {
            it.declarations.filterIsInstance<PatternDeclaration>()
        }.filter {
            it.isError
        }
        logger.info { "Found ${errorPredicates.size} error predicate(s) visible to the compilation" }
        if (errorPredicates.isEmpty()) {
            return PatternEvaluation(emptyMap(), emptyMap())
        }
        return patternEvaluator.evaluate(context.instanceTree, errorPredicates)
    }

}
