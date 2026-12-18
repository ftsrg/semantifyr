/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.scopes.CompilationScoped
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition

@CompilationScoped
class PatternEvaluatorProvider @Inject constructor(
    private val patternEvaluatorFactory: PatternEvaluator.Factory,
) {

    private val cache = mutableMapOf<Instance, PatternEvaluator>()

    fun getEvaluator(
        instance: Instance,
        definition: PatternDefinition,
    ): PatternEvaluator {
        val self = if (OxstsUtils.isClassMember(definition)) {
            instance
        } else {
            instance.tree.rootInstance
        }
        return cache.getOrPut(self) {
            patternEvaluatorFactory.create(self)
        }
    }

}
