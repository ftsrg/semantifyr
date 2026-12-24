/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.OppositeHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.SubsetHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RedefinableDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration
import org.eclipse.emf.ecore.EObject

class StaticReach @Inject constructor(
    private val builtinSymbolResolver: BuiltinSymbolResolver,
    private val domainMemberCollectionProvider: DomainMemberCollectionProvider,
    private val inheritanceHandler: InheritanceHandler,
    private val redefinitionHandler: RedefinitionHandler,
    private val oppositeHandler: OppositeHandler,
    private val subsetHandler: SubsetHandler,
    private val expressionTypeEvaluatorProvider: ExpressionTypeEvaluatorProvider,
) {

    fun reachedBy(caseClass: ClassDeclaration, catalogue: LibraryCatalogue): Set<String> {
        val reached = Search(caseClass, catalogue).run()
        return reached.flatMapTo(linkedSetOf()) {
            idsOf(it, catalogue)
        }
    }

    private fun idsOf(element: EObject, catalogue: LibraryCatalogue): List<String> {
        val id = catalogue.idOf(element) ?: return emptyList()
        if (element !is TransitionDeclaration) {
            return listOf(id)
        }
        return listOf(id) + element.eAllOfType<EObject>().mapNotNull {
            catalogue.idOf(it)
        }.filter {
            catalogue.elementOf(it).kind == ElementKind.Statement
        }
    }

    private data class Call(
        val target: RedefinableDeclaration,
        val holder: ClassDeclaration?,
    )

    private inner class Search(
        private val caseClass: ClassDeclaration,
        private val catalogue: LibraryCatalogue,
    ) {
        private val reached = linkedSetOf<EObject>()
        private val pending = ArrayDeque<EObject>()
        private val instantiated = linkedSetOf<ClassDeclaration>()
        private val calls = linkedSetOf<Call>()

        fun run(): Set<EObject> {
            instantiate(caseClass)
            // a global feature stands in every case of its context
            OxstsUtils.getGlobalFeatures(caseClass).filter(::holdsOnItsOwn).forEach(::reach)
            for (entry in listOf(
                builtinSymbolResolver.anythingInitTransition(caseClass),
                builtinSymbolResolver.anythingMainTransition(caseClass),
                builtinSymbolResolver.anythingProperty(caseClass),
            )) {
                call(Call(entry, caseClass))
            }
            while (pending.isNotEmpty()) {
                follow(pending.removeFirst())
            }
            return reached
        }

        private fun reach(element: EObject) {
            if (reached.add(element)) {
                pending += element
            }
        }

        private fun follow(element: EObject) {
            when (element) {
                is ClassDeclaration -> {
                    if (!isLibrary(element)) {
                        followModelClass(element)
                    }
                }
                is FeatureDeclaration -> {
                    followFeature(element)
                }
                is TransitionDeclaration,
                is PropertyDeclaration,
                -> {
                    followReferences(element)
                }
            }
        }

        private fun isLibrary(element: EObject): Boolean {
            return catalogue.contains(element) || builtinSymbolResolver.isBuiltin(element)
        }

        // what a test writes counts as used, whether or not anything calls it
        private fun followModelClass(declaration: ClassDeclaration) {
            declaration.members.filterIsInstance<FeatureDeclaration>().forEach(::reach)
            followReferences(declaration)
        }

        private fun followFeature(feature: FeatureDeclaration) {
            val type = feature.typeSpecification?.domain
            if (type is ClassDeclaration && (isInstantiated(feature) || !isLibrary(feature))) {
                instantiate(type)
            }
            feature.innerFeatures.forEach(::reach)
            feature.expression?.let(::followReferences)
            redefinitionHandler.getRedefinedDeclaration(feature)?.let(::reach)
            subsetHandler.getSupersets(feature).forEach(::reach)
            oppositeHandler.getOppositeFeatures(feature).forEach(::reach)
            for (declaration in instantiated.toList()) {
                reachOwnOpposites(declaration)
            }
        }

        private fun instantiate(declaration: ClassDeclaration) {
            if (!instantiated.add(declaration)) {
                return
            }
            catalogue.libraryClassOf(declaration)?.let(::reach)
            if (!isLibrary(declaration)) {
                generateSequence(declaration) {
                    it.superTypes.firstOrNull()
                }.takeWhile {
                    !isLibrary(it)
                }.forEach(::reach)
            }
            membersOf(declaration).filter(::holdsOnItsOwn).forEach(::reach)
            reachOwnOpposites(declaration)
            for (call in calls.toList()) {
                reachTarget(call, declaration)
            }
        }

        private fun membersOf(domain: DomainDeclaration): List<FeatureDeclaration> {
            return domainMemberCollectionProvider.getMemberCollection(domain).declarations.filterIsInstance<FeatureDeclaration>()
        }

        private fun holdsOnItsOwn(feature: FeatureDeclaration): Boolean {
            return feature.expression != null || OxstsUtils.isDerivedByPattern(feature) || isInstantiated(feature)
        }

        private fun isInstantiated(feature: FeatureDeclaration): Boolean {
            return feature.kind == FeatureKind.CONTAINMENT &&
                expressionTypeEvaluatorProvider.getEvaluator(feature).fromTypeSpecification(feature.typeSpecification).range == RangeEvaluation.ONE
        }

        private fun reachOwnOpposites(declaration: ClassDeclaration) {
            membersOf(declaration).filter {
                it !in reached
            }.filter { feature ->
                oppositeHandler.getOppositeFeatures(feature).any {
                    it in reached
                }
            }.forEach(::reach)
        }

        private fun followReferences(element: EObject) {
            for (expression in element.eAllOfType<Expression>()) {
                val named = when (expression) {
                    is NavigationSuffixExpression -> expression.member
                    is ElementReference -> expression.element
                    else -> null
                }
                when (named) {
                    is FeatureDeclaration -> {
                        reach(named)
                    }
                    is TransitionDeclaration,
                    is PropertyDeclaration,
                    -> {
                        call(Call(named, holderOf(expression)))
                    }
                }
            }
        }

        private fun holderOf(expression: Expression): ClassDeclaration? {
            val holder = (expression as? NavigationSuffixExpression)?.primary ?: return null
            return classOf(expressionTypeEvaluatorProvider.evaluate(holder).domain)
        }

        private fun classOf(domain: DomainDeclaration?): ClassDeclaration? {
            return when (domain) {
                is ClassDeclaration -> domain
                is FeatureDeclaration -> classOf(domain.typeSpecification?.domain)
                else -> null
            }
        }

        private fun call(call: Call) {
            if (calls.add(call)) {
                for (declaration in instantiated.toList()) {
                    reachTarget(call, declaration)
                }
            }
        }

        // a call reaches every redefinition that some class the case instantiates resolves it to
        private fun reachTarget(call: Call, declaration: ClassDeclaration) {
            if (call.holder != null && !inheritanceHandler.isSubDomainOf(declaration, call.holder)) {
                return
            }
            domainMemberCollectionProvider.getMemberCollection(declaration).resolveElementOrNull(call.target)?.let(::reach)
        }
    }
}
