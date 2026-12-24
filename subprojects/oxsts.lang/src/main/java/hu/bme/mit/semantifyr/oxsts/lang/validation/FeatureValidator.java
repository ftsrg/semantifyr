/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.OppositeHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.SubsetHandler;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class FeatureValidator extends ComposedOxstsValidator {

    private static final String SUBSETTERS_CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.validation.FeatureValidator.SUBSETTERS_CACHE_KEY";

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    private OppositeHandler oppositeHandler;

    @Inject
    private SubsetHandler subsetHandler;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private DomainMemberCollectionProvider domainMemberCollectionProvider;

    @Inject
    private InheritanceHandler inheritanceHandler;

    @Check
    public void checkOpposite(FeatureDeclaration featureDeclaration) {
        var opposite = featureDeclaration.getOpposite();
        if (opposite == null) {
            if (featureDeclaration.getKind() == FeatureKind.CONTAINER) {
                acceptError(
                        "Container feature must have an opposite.",
                        featureDeclaration,
                        OxstsIssueCodes.INCORRECT_OPPOSITE);
            }
            return;
        }
        var oppositeOpposite = opposite.getOpposite();
        if (oppositeOpposite == null) {
            acceptError(
                    "Expected feature to have opposite '%s'.".formatted(NamingUtil.getName(featureDeclaration)),
                    opposite,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        } else if (oppositeOpposite != featureDeclaration) {
            acceptError(
                    "Expected feature to have opposite '%s', got '%s' instead."
                            .formatted(NamingUtil.getName(featureDeclaration), NamingUtil.getName(oppositeOpposite)),
                    opposite,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        } else if (featureDeclaration.getKind() == FeatureKind.CONTAINER
                && opposite.getKind() != FeatureKind.CONTAINMENT) {
            acceptError(
                    "Container's opposite must be containment.",
                    featureDeclaration,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        } else if (featureDeclaration.getKind() == FeatureKind.CONTAINMENT
                && opposite.getKind() != FeatureKind.CONTAINER) {
            acceptError(
                    "Containment's opposite must be container.",
                    featureDeclaration,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        }
    }

    @Check
    public void checkDerivedFeatureHasOpposite(FeatureDeclaration featureDeclaration) {
        if (featureDeclaration.getKind() == FeatureKind.DERIVED
                && featureDeclaration.getOpposite() == null
                && oppositeHandler.getOppositeFeature(featureDeclaration) == null
                && !OxstsUtils.isDerivedByPattern(featureDeclaration)) {
            acceptError(
                    "A `derived refers` is computed from its opposite or its pattern, and '"
                            + featureDeclaration.getName()
                            + "' has neither.",
                    featureDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    @Check
    public void checkOppositeOfDerivedFeature(FeatureDeclaration featureDeclaration) {
        if (!isDerivedByOpposite(featureDeclaration)) {
            return;
        }
        var opposite = oppositeHandler.getOppositeFeature(featureDeclaration);
        if (opposite != null
                && isDerivedByOpposite(opposite)
                && subsetHandler.isSubsetOf(featureDeclaration, oppositeHandler.getOppositeFeature(opposite))) {
            acceptError(
                    "'%s' and its opposite '%s' are derived from each other, so neither has a value."
                            .formatted(NamingUtil.getName(featureDeclaration), NamingUtil.getName(opposite)),
                    featureDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.INCORRECT_OPPOSITE);
        }
    }

    private static boolean isDerivedByOpposite(FeatureDeclaration feature) {
        return feature.getKind() == FeatureKind.DERIVED && !OxstsUtils.isDerivedByPattern(feature);
    }

    @Check
    public void checkContainmentEntersThroughParent(FeatureDeclaration featureDeclaration) {
        if (featureDeclaration.getKind() != FeatureKind.CONTAINMENT
                || featureDeclaration.getTypeSpecification() == null
                || !(featureDeclaration.getTypeSpecification().getDomain() instanceof ClassDeclaration type)
                || type.eIsProxy()) {
            return;
        }
        var parent = builtinSymbolResolver.anythingParent(featureDeclaration);
        var resolved = domainMemberCollectionProvider.getMemberCollection(type).resolveElementOrNull(parent);
        if (!(resolved instanceof FeatureDeclaration redefinition) || redefinition == parent) {
            return;
        }
        var entry = oppositeHandler.getOppositeFeature(redefinition);
        if (entry != null && !subsetHandler.isSubsetOf(featureDeclaration, entry)) {
            acceptError(
                    "'" + featureDeclaration.getName() + "' cannot contain a '" + type.getName()
                            + "', which enters the tree only through '" + entry.getName() + "'.",
                    featureDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.CONTAINMENT_NOT_THROUGH_PARENT);
        }
    }

    @Check
    public void checkContainedTypesOfClass(ClassDeclaration classDeclaration) {
        checkContainedTypes(classDeclaration);
    }

    @Check
    public void checkContainedTypesOfFeature(FeatureDeclaration featureDeclaration) {
        if (!featureDeclaration.getInnerFeatures().isEmpty()) {
            checkContainedTypes(featureDeclaration);
        }
    }

    private void checkContainedTypes(DomainDeclaration holder) {
        var anythingChildren = builtinSymbolResolver.anythingChildren(holder);
        var members = domainMemberCollectionProvider.getMemberCollection(holder);
        if (!(members.resolveElementOrNull(anythingChildren) instanceof FeatureDeclaration children)
                || children == anythingChildren
                || children.getTypeSpecification() == null
                || !(children.getTypeSpecification().getDomain() instanceof ClassDeclaration childType)
                || childType.eIsProxy()) {
            return;
        }
        for (var member : members.getDeclarations()) {
            if (!(member instanceof FeatureDeclaration containment)
                    || containment == children
                    || containment.getKind() != FeatureKind.CONTAINMENT
                    || containment.getTypeSpecification() == null
                    || !(containment.getTypeSpecification().getDomain() instanceof ClassDeclaration type)
                    || type.eIsProxy()
                    || inheritanceHandler.isSubDomainOf(type, childType)) {
                continue;
            }
            var message = "A '%s' is no '%s', the type of the '%s' of '%s' that '%s' subsets."
                    .formatted(
                            type.getName(),
                            childType.getName(),
                            children.getName(),
                            holder.getName(),
                            containment.getName());
            if (containment.eContainer() == holder) {
                acceptError(
                        message,
                        containment,
                        OxstsPackage.Literals.FEATURE_DECLARATION__TYPE_SPECIFICATION,
                        0,
                        OxstsIssueCodes.INCORRECT_SUBSETS);
            } else if (children.eContainer() == holder) {
                acceptError(
                        message,
                        holder,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        0,
                        OxstsIssueCodes.INCORRECT_SUBSETS);
            }
        }
    }

    @Check
    public void checkSubsetsTarget(FeatureDeclaration featureDeclaration) {
        var superset = featureDeclaration.getSuperset();
        if (superset == null || superset.eIsProxy()) {
            return;
        }
        String reason;
        if (superset.getKind() == FeatureKind.DERIVED) {
            reason = "a `derived refers` holds the instances its opposite or its pattern gives it";
        } else if (superset.getExpression() != null) {
            reason = "a bound feature holds the instances its expression gives it";
        } else {
            return;
        }
        acceptError(
                "'"
                        + featureDeclaration.getName()
                        + "' cannot subset '"
                        + superset.getName()
                        + "': "
                        + reason
                        + ", so the instances of '"
                        + featureDeclaration.getName()
                        + "' would not reach it.",
                featureDeclaration,
                OxstsPackage.Literals.FEATURE_DECLARATION__SUPERSET,
                0,
                OxstsIssueCodes.INCORRECT_SUBSETS);
    }

    @Check
    public void checkRecursion(FeatureDeclaration featureDeclaration) {
        if (featureDeclaration.getExpression() == null) {
            return;
        }
        var visited = new HashSet<FeatureDeclaration>();
        for (var content : EcoreUtil2.eAllOfType(featureDeclaration.getExpression(), EObject.class)) {
            var read = readFeatureOrNull(content);
            if (read != null && reaches(read, featureDeclaration, visited)) {
                var message = "The value of '%s' depends on itself".formatted(featureDeclaration.getName());
                acceptError(
                        read == featureDeclaration
                                ? message + "."
                                : message + " through '%s'.".formatted(read.getName()),
                        content,
                        OxstsIssueCodes.RECURSIVE_FEATURE);
                return;
            }
        }
    }

    private boolean reaches(FeatureDeclaration from, FeatureDeclaration target, Set<FeatureDeclaration> visited) {
        if (from == target) {
            return true;
        }
        if (!visited.add(from)) {
            return false;
        }
        for (var read : featuresReadBy(from)) {
            if (reaches(read, target, visited)) {
                return true;
            }
        }
        return false;
    }

    private List<FeatureDeclaration> featuresReadBy(FeatureDeclaration feature) {
        if (feature.getExpression() != null) {
            return EcoreUtil2.eAllOfType(feature.getExpression(), EObject.class).stream()
                    .map(this::readFeatureOrNull)
                    .filter(Objects::nonNull)
                    .toList();
        }
        if (feature.getKind() != FeatureKind.DERIVED) {
            return subsettersInResourceSetOf(feature).getOrDefault(feature, List.of());
        }
        var opposite = oppositeHandler.getOppositeFeature(feature);
        return opposite == null || OxstsUtils.isDerivedByPattern(feature) ? List.of() : List.of(opposite);
    }

    private Map<FeatureDeclaration, List<FeatureDeclaration>> subsettersInResourceSetOf(EObject context) {
        return cache.get(SUBSETTERS_CACHE_KEY, context.eResource(), () -> {
            var subsetters = new HashMap<FeatureDeclaration, List<FeatureDeclaration>>();
            for (var feature :
                    OxstsUtils.getAllContentsOfType(context.eResource().getResourceSet(), FeatureDeclaration.class)) {
                for (var superset : subsetHandler.getSupersets(feature)) {
                    subsetters.computeIfAbsent(superset, _ -> new ArrayList<>()).add(feature);
                }
            }
            return subsetters;
        });
    }

    private FeatureDeclaration readFeatureOrNull(EObject content) {
        var element = switch (content) {
            case ElementReference reference -> reference.getElement();
            case NavigationSuffixExpression navigation -> navigation.getMember();
            default -> null;
        };
        return element instanceof FeatureDeclaration read && !read.eIsProxy() ? read : null;
    }
}
