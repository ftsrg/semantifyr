/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.coverage.recording.LibraryCatalogue
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CastExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NegationOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RedefinableDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator
import org.eclipse.xtext.EcoreUtil2

class LibraryPropertiesProvider @Inject constructor(
    private val builtinAnnotationHandler: BuiltinAnnotationHandler,
    private val redefinitionHandler: RedefinitionHandler,
    private val inheritanceHandler: InheritanceHandler,
    private val domainMemberCollectionProvider: DomainMemberCollectionProvider,
    private val expressionTypeEvaluatorProvider: ExpressionTypeEvaluatorProvider,
) {

    fun getPropertiesOnlyTraced(catalogue: LibraryCatalogue): Set<PropertyDeclaration> {
        val called = catalogue.measuredElements.flatMap { element ->
            element.eAllOfType<Expression>().mapNotNull(::namedPropertyOrNull)
        }.map(::firstDeclarationOf).toSet()
        return propertiesOf(catalogue).filter {
            builtinAnnotationHandler.isPropertyTraced(it) && firstDeclarationOf(it) !in called
        }.toSet()
    }

    // a property is temporal when whatever it may call is, so those that are not are taken away until none is left
    fun getTemporalProperties(catalogue: LibraryCatalogue): Set<PropertyDeclaration> {
        val classes = catalogue.measuredElements.filterIsInstance<ClassDeclaration>().filterNot(ClassDeclaration::isAbstract)
        val temporal = propertiesOf(catalogue).filterNot(PropertyDeclaration::isAbstract).toMutableSet()
        do {
            val isChanged = temporal.retainAll {
                isTemporal(it.expression, classes, temporal)
            }
        } while (isChanged)
        return temporal
    }

    private fun propertiesOf(catalogue: LibraryCatalogue): List<PropertyDeclaration> {
        return catalogue.measuredElements.filterIsInstance<PropertyDeclaration>()
    }

    private fun isTemporal(
        expression: Expression,
        classes: List<ClassDeclaration>,
        temporal: Set<PropertyDeclaration>,
    ): Boolean {
        return when (expression) {
            is TemporalOperator -> true
            is CastExpression -> isTemporal(expression.body, classes, temporal)
            is NegationOperator -> isTemporal(expression.body, classes, temporal)
            is IfThenElse -> isTemporal(expression.then, classes, temporal) && isTemporal(expression.`else`, classes, temporal)
            is CallSuffixExpression -> {
                val targets = targetsOf(expression, classes)
                targets.isNotEmpty() && temporal.containsAll(targets)
            }
            else -> false
        }
    }

    private fun targetsOf(call: CallSuffixExpression, classes: List<ClassDeclaration>): Set<PropertyDeclaration> {
        val property = namedPropertyOrNull(call.primary) ?: return emptySet()
        val holder = holderOf(call.primary) ?: return emptySet()
        return classes.filter {
            inheritanceHandler.isSubDomainOf(it, holder)
        }.mapNotNull {
            domainMemberCollectionProvider.getMemberCollection(it).resolveElementOrNull(property) as? PropertyDeclaration
        }.toSet()
    }

    private fun holderOf(reference: Expression): ClassDeclaration? {
        if (reference is NavigationSuffixExpression) {
            return classOf(expressionTypeEvaluatorProvider.evaluate(reference.primary).domain)
        }
        return EcoreUtil2.getContainerOfType(reference, ClassDeclaration::class.java)
    }

    private fun classOf(domain: DomainDeclaration?): ClassDeclaration? {
        return when (domain) {
            is ClassDeclaration -> domain
            is FeatureDeclaration -> classOf(domain.typeSpecification?.domain)
            else -> null
        }
    }

    private fun namedPropertyOrNull(expression: Expression): PropertyDeclaration? {
        return when (expression) {
            is NavigationSuffixExpression -> expression.member
            is ElementReference -> expression.element
            else -> null
        } as? PropertyDeclaration
    }

    private fun firstDeclarationOf(property: PropertyDeclaration): RedefinableDeclaration {
        return generateSequence<RedefinableDeclaration>(property) {
            redefinitionHandler.getRedefinedDeclaration(it)
        }.last()
    }
}
