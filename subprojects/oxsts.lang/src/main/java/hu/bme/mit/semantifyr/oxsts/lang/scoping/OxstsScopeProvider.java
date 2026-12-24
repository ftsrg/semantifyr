/*
 * SPDX-FileCopyrightText: 2023-2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.scoping;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.MetaConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ImmutableTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.*;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.resource.ISelectable;
import org.eclipse.xtext.scoping.ICaseInsensitivityHelper;
import org.eclipse.xtext.scoping.IScope;
import org.eclipse.xtext.scoping.Scopes;
import org.eclipse.xtext.scoping.impl.SelectableBasedScope;
import org.eclipse.xtext.util.Tuples;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class OxstsScopeProvider extends AbstractOxstsScopeProvider {

    private static final Logger logger = LoggerFactory.getLogger(OxstsScopeProvider.class);

    private static final String VISIBLE_MEMBERS_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.scoping.OxstsScopeProvider.VISIBLE_MEMBERS";

    @Inject
    private ExpressionTypeEvaluatorProvider expressionTypeEvaluatorProvider;

    @Inject
    private DomainMemberCollectionProvider domainMemberCollectionProvider;

    @Inject
    private MetaConstantExpressionEvaluatorProvider metaConstantExpressionEvaluatorProvider;

    @Inject
    private ICaseInsensitivityHelper caseInsensitivityHelper;

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    private IQualifiedNameProvider qualifiedNameProvider;

    @Override
    public IScope getScope(EObject context, EReference reference) {
        if (context == null || context.eResource() == null) {
            return IScope.NULLSCOPE;
        }

        return calculateScope(context, reference);
    }

    protected IScope calculateScope(EObject context, EReference reference) {
        if (reference == OxstsPackage.Literals.FEATURE_DECLARATION__SUPERSET) {
            return calculateFeatureSuperSetsScope(context, reference);
        }

        if (reference == OxstsPackage.Literals.REDEFINABLE_DECLARATION__REDEFINED) {
            return calculateFeatureRedefinedScope(context, reference);
        }

        if (reference == OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE) {
            return calculateOppositeScope(context, reference);
        }

        if (reference == OxstsPackage.Literals.PATTERN_ATOM__SYMBOL) {
            return calculatePatternSymbolScope(context, reference);
        }

        if (reference == OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE) {
            return calculatePatternVariableScope(context);
        }

        // a feature's scope needs its type, so the type resolves outside the feature
        if (reference == OxstsPackage.Literals.TYPE_SPECIFICATION__DOMAIN) {
            if (context instanceof TypeSpecification) {
                var container = context.eContainer();
                if (container instanceof FeatureDeclaration) {
                    return super.getScope(container.eContainer(), reference);
                }
            } else if (context instanceof FeatureDeclaration) {
                return super.getScope(context.eContainer(), reference);
            }
        }

        if (reference == OxstsPackage.Literals.ARGUMENT__PARAMETER) {
            var parent = context.eContainer();

            if (parent instanceof Annotation annotation) {
                var declaration = annotation.getDeclaration();

                if (declaration.eIsProxy()) {
                    return IScope.NULLSCOPE;
                }

                return scopeFor(declaration.getParameters());
            } else if (parent instanceof CallSuffixExpression callExpression) {
                if (isUnresolved(callExpression.getPrimary())) {
                    return IScope.NULLSCOPE;
                }
                var called = metaConstantExpressionEvaluatorProvider.evaluate(callExpression.getPrimary());
                if (called instanceof ParametricDeclaration parametricDeclaration) {
                    return scopeFor(parametricDeclaration.getParameters());
                }
                return IScope.NULLSCOPE;
            }

            return IScope.NULLSCOPE;
        }

        if (reference == OxstsPackage.Literals.FIELD_ASSIGNMENT__FIELD) {
            var recordLiteral = EcoreUtil2.getContainerOfType(context, RecordLiteral.class);
            var record = recordLiteral == null ? null : recordLiteral.getRecord();
            if (record == null || record.eIsProxy()) {
                return IScope.NULLSCOPE;
            }
            return scopeFor(reference, domainMemberCollectionProvider.getMembers(record));
        }

        if (context instanceof NavigationSuffixExpression navigationSuffixExpression) {
            var primary = navigationSuffixExpression.getPrimary();
            var primaryEvaluation = expressionTypeEvaluatorProvider.evaluate(primary);

            if (primaryEvaluation
                    instanceof ImmutableTypeEvaluation(DomainDeclaration domainDeclaration, RangeEvaluation _)) {
                var members = domainMemberCollectionProvider.getMembers(domainDeclaration);
                return scopeFor(reference, members);
            }

            return IScope.NULLSCOPE;
        }

        return super.getScope(context, reference);
    }

    protected IScope calculatePatternSymbolScope(EObject context, EReference reference) {
        var definition = EcoreUtil2.getContainerOfType(context, PatternDefinition.class);
        if (definition == null) {
            return IScope.NULLSCOPE;
        }
        var outerScope = super.getScope(definition.eContainer(), reference);
        var modelPackage = EcoreUtil2.getContainerOfType(definition, OxstsModelPackage.class);
        return new PatternSymbolScope(
                outerScope, context, domainMemberCollectionProvider, qualifiedNameProvider, () -> {
                    return cache.get(Tuples.create(VISIBLE_MEMBERS_KEY, modelPackage), modelPackage.eResource(), () -> {
                        return computeVisibleMembers(modelPackage, reference);
                    });
                });
    }

    protected IScope calculatePatternVariableScope(EObject context) {
        var variables = new ArrayList<NamedElement>();
        if (context instanceof PatternVariableReference reference && reference.getSingletonVariable() != null) {
            variables.add(reference.getSingletonVariable());
        }
        for (var current = context; current != null; current = current.eContainer()) {
            if (current instanceof PatternQuantifier quantifier) {
                variables.addAll(quantifier.getImplicitVariables());
            }
            if (current instanceof PatternDefinition definition) {
                variables.addAll(OxstsUtils.getPatternParameters(definition));
                break;
            }
        }
        return scopeFor(variables);
    }

    protected PatternSymbolScope.VisibleMembers computeVisibleMembers(
            OxstsModelPackage modelPackage, EReference reference) {
        var packageScope = ((OxstsLocalScopeProvider) getDelegate()).getUnrecordedPackageScope(modelPackage, reference);
        var classes = new ArrayList<ClassDeclaration>();
        var members = new LinkedHashMap<String, Set<Declaration>>();
        for (var description : packageScope.getAllElements()) {
            if (description.getName().getSegmentCount() != 1
                    || !OxstsPackage.Literals.CLASS_DECLARATION.isSuperTypeOf(description.getEClass())) {
                continue;
            }
            var classDeclaration = (ClassDeclaration) EcoreUtil.resolve(description.getEObjectOrProxy(), modelPackage);
            if (classDeclaration.eIsProxy()) {
                continue;
            }
            classes.add(classDeclaration);
            addVisibleMembers(classDeclaration.getMembers(), members);
        }
        return new PatternSymbolScope.VisibleMembers(classes, members);
    }

    private void addVisibleMembers(List<? extends Declaration> declarations, Map<String, Set<Declaration>> members) {
        for (var member : declarations) {
            if (member instanceof FeatureDeclaration feature) {
                if (!feature.isRedefine()) {
                    addVisibleMember(feature, members);
                }
                addVisibleMembers(feature.getInnerFeatures(), members);
            } else if (member instanceof VariableDeclaration) {
                addVisibleMember(member, members);
            }
        }
    }

    private void addVisibleMember(Declaration member, Map<String, Set<Declaration>> members) {
        members.computeIfAbsent(NamingUtil.getName(member), ignored -> {
                    return new LinkedHashSet<>();
                })
                .add(member);
    }

    protected IScope calculateOppositeScope(EObject context, EReference reference) {
        var featureDeclaration = EcoreUtil2.getContainerOfType(context, FeatureDeclaration.class);
        if (featureDeclaration == null) {
            return IScope.NULLSCOPE;
        }
        var domain = featureDeclaration.getTypeSpecification().getDomain();

        if (!(domain instanceof ClassDeclaration classDeclaration) || domain.eIsProxy()) {
            return IScope.NULLSCOPE;
        }

        return scopeFor(reference, domainMemberCollectionProvider.getMembers(classDeclaration));
    }

    protected IScope calculateFeatureSuperSetsScope(EObject context, EReference reference) {
        if (!(context.eContainer() instanceof DomainDeclaration container)) {
            return super.getScope(context, reference);
        }

        return scopeFor(reference, domainMemberCollectionProvider.getMembers(container));
    }

    protected IScope calculateFeatureRedefinedScope(EObject context, EReference reference) {
        var container = (DomainDeclaration) context.eContainer();

        return scopeFor(
                reference,
                domainMemberCollectionProvider.getParentCollection(container).getMemberSelectable());
    }

    protected IScope scopeFor(EReference reference, ISelectable selectable) {
        return SelectableBasedScope.createScope(
                IScope.NULLSCOPE,
                selectable,
                reference.getEReferenceType(),
                caseInsensitivityHelper.isIgnoreCase(reference));
    }

    protected IScope scopeFor(Iterable<? extends Element> elements) {
        return Scopes.scopeFor(elements, QualifiedName.wrapper(NamingUtil::getName), IScope.NULLSCOPE);
    }

    private static boolean isUnresolved(Expression primary) {
        return switch (primary) {
            case NavigationSuffixExpression navigation ->
                navigation.getMember() == null || navigation.getMember().eIsProxy();
            case ElementReference reference ->
                reference.getElement() == null || reference.getElement().eIsProxy();
            case null, default -> false;
        };
    }
}
