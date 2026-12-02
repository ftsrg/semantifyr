/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauses
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import org.eclipse.xtext.EcoreUtil2

// right after instantiation: the visible error predicates, the derived features and the patterns expressions call, evaluated once
class PatternStage @Inject constructor(
    private val compilationPackages: CompilationPackages,
    private val patternEvaluator: PatternEvaluator,
    private val patternResults: PatternResults,
    private val patternViolationReporter: PatternViolationReporter,
    private val inheritanceHandler: InheritanceHandler,
    private val patternClauses: PatternClauses,
) {

    private val logger by loggerFactory()

    fun run(context: InstantiatedCompilationContext) {
        val caseClass = context.inlinedOxsts.classDeclaration
        val instanceClasses = context.instanceTree.rootInstance.treeSequence().flatMap {
            inheritanceHandler.getTransitiveSuperDomains(it.domain)
        }.filterIsInstance<ClassDeclaration>().toSet()
        val visibleFiles = compilationPackages.visiblePackageFiles(caseClass, instanceClasses)
        val visibleDefinitions = visibleFiles.flatMap {
            EcoreUtil2.eAllOfType(it, PatternDefinition::class.java)
        }
        val errorPredicates = visibleDefinitions.filterIsInstance<PatternDeclaration>().filter {
            it.isError
        }
        val derivedFeatures = visibleDefinitions.filterIsInstance<FeatureDeclaration>().filter {
            it.bodies.isNotEmpty()
        }
        // a called pattern with inputs is evaluated for the inputs of each call
        val calledPatterns = calledPatternsOf(caseClass).filter {
            patternClauses.inputsOf(it).isEmpty()
        }
        val definitions = LinkedHashSet<PatternDefinition>(errorPredicates + derivedFeatures + calledPatterns)
        logger.info { "Found ${errorPredicates.size} error predicate(s), ${derivedFeatures.size} derived feature(s) and ${calledPatterns.size} called pattern(s)" }
        if (definitions.isEmpty()) {
            patternResults.publish(PatternEvaluation.EMPTY, context.instanceTree)
            return
        }

        val result = patternEvaluator.evaluate(context.instanceTree, definitions)
        val division = result.divisionsByZero.firstOrNull()
        if (division != null) {
            val pattern = PatternClauses.definitionOf(division) as NamedElement
            sourceError(division, "Pattern '${pattern.name}' divides by zero")
        }
        patternResults.publish(result.evaluation, context.instanceTree)
        patternViolationReporter.report(result.evaluation, errorPredicates, derivedFeatures, context)
    }

    // a call can stand in any file the compilation reads, so every file is searched
    private fun calledPatternsOf(caseClass: ClassDeclaration): Set<PatternDeclaration> {
        val resources = caseClass.eResource().resourceSet.resources.toList()
        return resources.flatMap {
            it.contents
        }.filterIsInstance<OxstsModelPackage>().flatMap {
            EcoreUtil2.eAllOfType(it, CallSuffixExpression::class.java)
        }.mapNotNull {
            (it.primary as? ElementReference)?.element as? PatternDeclaration
        }.toSet()
    }

}
