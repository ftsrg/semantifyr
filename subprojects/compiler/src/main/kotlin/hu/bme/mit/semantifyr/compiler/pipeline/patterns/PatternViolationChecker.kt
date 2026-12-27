/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration

class PatternViolationChecker @Inject constructor(
    private val patternCollector: PatternCollector,
    private val patternEvaluatorProvider: PatternEvaluatorProvider,
    private val multiplicityRangeEvaluator: MultiplicityRangeEvaluator,
) {

    private val logger by loggerFactory()

    fun check(instanceTree: InstanceTree): List<PatternViolation> {
        val definitions = patternCollector.checkedPatterns(instanceTree)
        logger.debug { "Checking ${definitions.size} error and warning predicate(s) and derived feature(s)" }
        val violations = mutableListOf<PatternViolation>()
        for (definition in definitions) {
            for (holder in patternCollector.holdersOf(definition, instanceTree.rootInstance)) {
                val evaluator = patternEvaluatorProvider.getEvaluator(holder, definition)
                when (definition) {
                    is PatternDeclaration -> {
                        for (match in evaluator.matchesOf(definition)) {
                            violations += if (definition.isWarning) {
                                PatternViolation.WarningPredicate(definition, match)
                            } else {
                                PatternViolation.ErrorPredicate(definition, match)
                            }
                        }
                    }
                    is FeatureDeclaration -> {
                        val count = evaluator.valuesOf(definition).size
                        val range = multiplicityRangeEvaluator.evaluate(definition.typeSpecification)
                        if (count < range.lowerBound || count > range.upperBound) {
                            violations += PatternViolation.Multiplicity(definition, holder, count, range)
                        }
                    }
                }
            }
        }
        return violations
    }

}
