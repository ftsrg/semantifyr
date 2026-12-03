/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import org.eclipse.xtext.EcoreUtil2

class PatternStage @Inject constructor(
    private val errorPredicateVisibility: ErrorPredicateVisibility,
    private val patternEvaluator: PatternEvaluator,
    private val patternViolationReporter: PatternViolationReporter,
    private val inheritanceHandler: InheritanceHandler,
) {

    private val logger by loggerFactory()

    fun run(context: InstantiatedCompilationContext) {
        val caseClass = context.inlinedOxsts.classDeclaration
        val instanceClasses = context.instanceTree.rootInstance.treeSequence().flatMap {
            inheritanceHandler.getTransitiveSuperDomains(it.domain)
        }.filterIsInstance<ClassDeclaration>().toSet()
        val callable = errorPredicateVisibility.callablePackageFiles(caseClass, instanceClasses).flatMap {
            EcoreUtil2.eAllOfType(it, PatternDefinition::class.java)
        }.filter {
            it is PatternDeclaration || (it is FeatureDeclaration && it.bodies.isNotEmpty())
        }
        patternEvaluator.begin(context.instanceTree, callable)
        val definitions = errorPredicateVisibility.visiblePackageFiles(caseClass, instanceClasses).flatMap {
            EcoreUtil2.eAllOfType(it, PatternDefinition::class.java)
        }
        val errorPredicates = definitions.filterIsInstance<PatternDeclaration>().filter {
            it.isError
        }
        val derivedFeatures = definitions.filterIsInstance<FeatureDeclaration>().filter {
            it.bodies.isNotEmpty()
        }
        logger.info { "Found ${errorPredicates.size} error predicate(s) and ${derivedFeatures.size} derived feature(s)" }
        val evaluated = errorPredicates + derivedFeatures
        if (evaluated.isNotEmpty()) {
            patternEvaluator.evaluate(evaluated, caseClass)
        }
        patternViolationReporter.report(errorPredicates, derivedFeatures, context)
    }

}
