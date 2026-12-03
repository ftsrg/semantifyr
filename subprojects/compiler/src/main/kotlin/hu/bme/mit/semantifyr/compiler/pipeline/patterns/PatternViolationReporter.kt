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
import hu.bme.mit.semantifyr.compiler.pipeline.utils.PackageFiles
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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.eclipse.emf.ecore.EObject
import org.eclipse.emf.ecore.resource.Resource
import org.eclipse.xtext.EcoreUtil2

class PatternViolationReporter @Inject constructor(
    private val packageFiles: PackageFiles,
    private val patternEvaluator: PatternEvaluator,
    private val multiplicityRangeEvaluator: MultiplicityRangeEvaluator,
    private val compileTimeExpressionEvaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val inheritanceHandler: InheritanceHandler,
) {

    fun report(
        errorPredicates: List<PatternDeclaration>,
        derivedFeatures: List<FeatureDeclaration>,
        context: InstantiatedCompilationContext,
    ) {
        val caseClass = context.inlinedOxsts.classDeclaration
        val casePackage = EcoreUtil2.getContainerOfType(caseClass, OxstsModelPackage::class.java)
        val casePackageResources = packageFiles.filesOf(casePackage).map {
            it.eResource()
        }.toSet()
        val violations = mutableListOf<PatternViolation>()
        for (predicate in errorPredicates) {
            for (match in patternEvaluator.matchesOf(predicate, predicate)) {
                val location = locationOf(match.firstInstance, casePackageResources) ?: caseClass
                violations += PatternViolation(location, predicate, match, "Error predicate '${predicate.name}' matches $match")
            }
        }
        val instances = context.instanceTree.rootInstance.treeSequence().toList()
        for (feature in derivedFeatures) {
            val owner = feature.eContainer() as ClassDeclaration
            for (holder in instances) {
                if (owner !in inheritanceHandler.getTransitiveSuperDomains(holder.domain)) {
                    continue
                }
                val count = patternEvaluator.valuesOf(feature, holder, feature).size.toLong()
                val range = multiplicityOf(feature, holder)
                if (count < range.lowerBound || count > range.upperBound) {
                    val location = locationOf(holder, casePackageResources) ?: caseClass
                    violations += PatternViolation(location, feature, PatternMatch(listOf(holder)), "Derived feature '${feature.name}' of ${instancePath(holder)} holds $count instance(s), outside its multiplicity ${textOf(range)}")
                }
            }
        }
        if (violations.isNotEmpty()) {
            throw PatternViolationException(violations)
        }
    }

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

    // a library's declaration is no place a user can fix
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
    val source: NamedElement,
    val match: PatternMatch,
    private val description: String,
    val locationText: String = SourceLocation.prefixFor(location).removeSuffix(": "),
) {

    val message: String
        get() = if (locationText.isEmpty()) {
            description
        } else {
            "$locationText: $description"
        }

    fun locatedAt(text: String): PatternViolation {
        return PatternViolation(location, source, match, description, text)
    }

}

class PatternViolationException(
    val violations: List<PatternViolation>,
) : RuntimeException(
    violations.joinToString("\n") {
        it.message
    },
)
