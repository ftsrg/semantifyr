/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import kotlin.coroutines.cancellation.CancellationException

class InstanceValues(
    private val evaluatorProvider: CompileTimeExpressionEvaluatorProvider,
    private val domainMemberCollectionProvider: DomainMemberCollectionProvider,
) {
    private val logger by loggerFactory()

    private val values = mutableMapOf<Instance, Map<FeatureDeclaration, Set<Instance>>>()

    fun of(instance: Instance): Map<FeatureDeclaration, Set<Instance>> {
        return values.getOrPut(instance) {
            featuresOf(instance).filter {
                it.typeSpecification?.domain != null && !OxstsUtils.isTypedByData(it)
            }.associateWith {
                evaluate(instance, it)
            }
        }
    }

    // a feature typed by data holds a value as soon as it is given one
    fun dataFeaturesOf(instance: Instance): List<FeatureDeclaration> {
        return featuresOf(instance).filter {
            it.typeSpecification?.domain != null && OxstsUtils.isTypedByData(it) && it.expression != null
        }
    }

    fun resolve(instance: Instance, feature: FeatureDeclaration): FeatureDeclaration? {
        return domainMemberCollectionProvider.getMemberCollection(instance.domain).resolveElementOrNull(feature) as? FeatureDeclaration
    }

    private fun featuresOf(instance: Instance): List<FeatureDeclaration> {
        return domainMemberCollectionProvider.getMemberCollection(instance.domain).declarations.filterIsInstance<FeatureDeclaration>().distinct()
    }

    // a value nothing in the case reads may have no evaluation, and recording must not fail the compilation
    private fun evaluate(instance: Instance, feature: FeatureDeclaration): Set<Instance> {
        val evaluation = try {
            evaluatorProvider.evaluate(instance, OxstsFactory.createElementReference(feature))
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: EvaluationFailureException) {
            logger.debug { "${feature.name} of '${instance.name}' has no value: ${exception.message}" }
            return emptySet()
        } catch (exception: IllegalStateException) {
            logger.debug { "${feature.name} of '${instance.name}' has no value: ${exception.message}" }
            return emptySet()
        }
        return (evaluation as? InstanceEvaluation)?.instances.orEmpty()
    }
}
