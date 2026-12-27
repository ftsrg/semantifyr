/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext

class OxstsPatternChecker @Inject constructor(
    private val refineryModelProvider: RefineryModelProvider,
    private val patternViolationChecker: PatternViolationChecker,
    private val patternViolationReporter: PatternViolationReporter,
) {

    fun check(instantiated: InstantiatedCompilationContext): List<LocatedDiagnostic> {
        val instanceTree = instantiated.instanceTree
        if (refineryModelProvider.getModelOrNull(instanceTree) == null) {
            return emptyList()
        }
        val violations = patternViolationChecker.check(instanceTree)
        val (warnings, errors) = patternViolationReporter.diagnosticsOf(instanceTree, violations).partition {
            it.violation is PatternViolation.WarningPredicate
        }
        if (errors.isNotEmpty()) {
            throw LocatedDiagnosticException(errors)
        }
        return warnings
    }

}
