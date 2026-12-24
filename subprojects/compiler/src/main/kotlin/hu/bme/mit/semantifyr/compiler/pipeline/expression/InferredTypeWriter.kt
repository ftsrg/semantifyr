/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.expression

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.VariableTypeEvaluator
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

class InferredTypeWriter @Inject constructor(
    private val variableTypeEvaluator: VariableTypeEvaluator,
) {

    fun writeInferredType(target: VariableDeclaration, source: VariableDeclaration) {
        if (target.typeSpecification != null) {
            return
        }
        val type = variableTypeEvaluator.evaluate(source)
        val domain = type.domain
        if (domain == null || type.range.isPerInstance) {
            sourceError(source, "The type of variable '${source.name}' cannot be inferred from its initializer")
        }
        target.typeSpecification = OxstsFactory.createTypeSpecification().also {
            it.domain = datatypeOf(domain)
            if (type.range.lowerBound != 1L || type.range.upperBound != 1L) {
                it.multiplicity = OxstsFactory.createDefiniteMultiplicity().also { multiplicity ->
                    multiplicity.expression = OxstsFactory.createRangeExpression().also { range ->
                        range.left = OxstsFactory.createLiteralInteger(type.range.lowerBound.toInt())
                        range.right = upperBoundOf(type.range)
                    }
                }
            }
        }
    }

    private fun datatypeOf(domain: DomainDeclaration): DomainDeclaration {
        if (domain is FeatureDeclaration && !OxstsUtils.isInstanceFeature(domain)) {
            return datatypeOf(domain.typeSpecification.domain)
        }
        return domain
    }

    private fun upperBoundOf(range: RangeEvaluation): Expression {
        if (range.upperBound == RangeEvaluation.INFINITY) {
            return OxstsFactory.createLiteralInfinity()
        }
        return OxstsFactory.createLiteralInteger(range.upperBound.toInt())
    }

}
