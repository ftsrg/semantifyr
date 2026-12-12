/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext

class OxstsPatternChecker @Inject constructor(
    private val refineryModelProvider: RefineryModelProvider,
    private val patternViolationChecker: PatternViolationChecker,
    private val patternViolationReporter: PatternViolationReporter,
) {

    fun check(instantiated: InstantiatedCompilationContext) {
        val instanceTree = instantiated.instanceTree
        if (refineryModelProvider.getModelOrNull(instanceTree) == null) {
            return
        }
        val violations = patternViolationChecker.check(instanceTree)
        if (violations.isNotEmpty()) {
            throw LocatedDiagnosticException(patternViolationReporter.diagnosticsOf(instanceTree, violations))
        }
    }

}
