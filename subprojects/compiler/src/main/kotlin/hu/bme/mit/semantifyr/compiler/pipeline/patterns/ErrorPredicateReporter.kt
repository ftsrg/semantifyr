/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.parentSequence
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.resource.Resource

class ErrorPredicateReporter @Inject constructor(
    private val compilationPackages: CompilationPackages,
) {

    fun report(
        evaluation: PatternEvaluation,
        context: InstantiatedCompilationContext,
    ) {
        val caseClass = context.inlinedOxsts.classDeclaration
        val casePackageResources = compilationPackages.casePackageFiles(caseClass).map {
            it.eResource()
        }.toSet()
        val violations = evaluation.patterns.filter {
            it.isError
        }.flatMap { pattern ->
            evaluation.matchesOf(pattern).map {
                PatternViolation(pattern, it, locationOf(it.arguments.firstOrNull(), casePackageResources) ?: caseClass)
            }
        }
        if (violations.isNotEmpty()) {
            throw PatternViolationException(violations)
        }
    }

    // the declaration nearest the first argument's instance that the case's package makes, never one of a library
    private fun locationOf(
        instance: Instance?,
        casePackageResources: Set<Resource>,
    ): EObject? {
        return instance?.parentSequence()?.map {
            it.domain
        }?.firstOrNull {
            it is FeatureDeclaration && it.eResource() in casePackageResources
        }
    }

}

class PatternViolation(
    val pattern: PatternDeclaration,
    val match: PatternMatch,
    val location: EObject,
) {

    val message: String
        get() = "${SourceLocation.prefixFor(location)}Error predicate '${pattern.name}' matches $match"

}

class PatternViolationException(
    val violations: List<PatternViolation>,
) : RuntimeException(
    violations.joinToString("\n") {
        it.message
    },
)
