/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.parentSequence
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DefiniteMultiplicity
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.resource.Resource

// every violation of a compilation fails it as one compile error, each located in the case's package
class PatternViolationReporter @Inject constructor(
    private val compilationPackages: CompilationPackages,
    private val patternResults: PatternResults,
    private val multiplicityRangeEvaluator: MultiplicityRangeEvaluator,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val inheritanceHandler: InheritanceHandler,
) {

    fun report(
        evaluation: PatternEvaluation,
        errorPredicates: List<PatternDeclaration>,
        derivedFeatures: List<FeatureDeclaration>,
        context: InstantiatedCompilationContext,
    ) {
        val caseClass = context.inlinedOxsts.classDeclaration
        val casePackageResources = compilationPackages.casePackageFiles(caseClass).map {
            it.eResource()
        }.toSet()
        val violations = mutableListOf<PatternViolation>()
        for (predicate in errorPredicates) {
            for (match in evaluation.matchesOf(predicate)) {
                val location = locationOf(match.firstInstance, casePackageResources) ?: caseClass
                violations += PatternViolation(location, "Error predicate '${predicate.name}' matches $match")
            }
        }
        val instances = context.instanceTree.rootInstance.treeSequence().toList()
        for (feature in derivedFeatures) {
            val owner = feature.eContainer() as ClassDeclaration
            for (holder in instances) {
                if (owner !in inheritanceHandler.getTransitiveSuperDomains(holder.domain)) {
                    continue
                }
                val count = patternResults.valuesOf(feature, holder, feature).size.toLong()
                val range = multiplicityOf(feature, holder)
                if (count < range.lowerBound || count > range.upperBound) {
                    val location = locationOf(holder, casePackageResources) ?: caseClass
                    violations += PatternViolation(location, "Derived feature '${feature.name}' of ${instancePath(holder)} holds $count instance(s), outside its multiplicity ${textOf(range)}")
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw PatternViolationException(violations)
        }
    }

    // a multiplicity bound to a feature of the holder is evaluated on the holder
    private fun multiplicityOf(
        feature: FeatureDeclaration,
        holder: Instance,
    ): RangeEvaluation {
        val range = multiplicityRangeEvaluator.evaluate(feature.typeSpecification)
        val multiplicity = feature.typeSpecification.multiplicity
        if (!range.isPerInstance || multiplicity !is DefiniteMultiplicity) {
            return range
        }
        return when (val evaluation = compileTimeExpressionEvaluatorProvider.evaluate(holder, multiplicity.expression)) {
            is RangeEvaluation -> evaluation
            is IntegerEvaluation -> RangeEvaluation.of(evaluation.value.toLong())
            else -> range
        }
    }

    private fun textOf(range: RangeEvaluation): String {
        val upper = if (range.upperBound == RangeEvaluation.INFINITY) {
            "*"
        } else {
            range.upperBound.toString()
        }
        return "[${range.lowerBound}..$upper]"
    }

    // the declaration nearest the instance that the case's package makes, never one of a library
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
    val location: EObject,
    val description: String,
    private val locationText: String = SourceLocation.prefixFor(location),
) {

    val message: String
        get() = "$locationText$description"

    fun locatedAt(text: String): PatternViolation {
        return PatternViolation(location, description, text)
    }

}

class PatternViolationException(
    val violations: List<PatternViolation>,
) : RuntimeException(
    violations.joinToString("\n") {
        it.message
    },
)
