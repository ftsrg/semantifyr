/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.AbstractMemberAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PropertyTypeHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParametricDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RedefinableDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.stream.Collectors;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class InheritanceValidator extends ComposedOxstsValidator {

    @Inject
    private RedefinitionHandler redefinitionHandler;

    @Inject
    private DomainMemberCollectionProvider domainMemberCollectionProvider;

    @Inject
    private AbstractMemberAnalysis abstractMemberAnalysis;

    @Inject
    private PropertyTypeHandler propertyTypeHandler;

    @Inject
    private BuiltinAnnotationHandler builtinAnnotationHandler;

    // TODO: blocked while a concrete class may declare a `features` slot that its subsetters fill
    //    @Check
    //    public void featuresMustBeInAbstractClass(FeatureDeclaration featureDeclaration) {
    //        if (featureDeclaration.getKind() == FeatureKind.FEATURE &&
    // featureDeclaration.eContainer() instanceof ClassDeclaration containerClass && !
    // containerClass.isAbstract()) {
    //            acceptError("Abstract features can only be declared in abstract classes.",
    // featureDeclaration, OxstsPackage.Literals.NAMED_ELEMENT__NAME, 0,
    // MEMBER_NOT_IN_ABSTRACT_CLASS);
    //        }
    //    }

    // TODO: blocked until a feature can be declared abstract, which no feature kind marks today
    //    @Check
    //    public void featuresMustBeInAbstractFeatures(FeatureDeclaration featureDeclaration) {
    //        if (featureDeclaration.getKind() == FeatureKind.FEATURE &&
    // featureDeclaration.eContainer() instanceof FeatureDeclaration containerFeature &&
    // featureDeclaration.getKind() != FeatureKind.FEATURE) {
    //            acceptError("Abstract features can only be declared in abstract features.",
    // featureDeclaration, OxstsPackage.Literals.NAMED_ELEMENT__NAME, 0,
    // MEMBER_NOT_IN_ABSTRACT_CLASS);
    //        }
    //    }

    @Check
    public void abstractTransitionMustBeInAbstractClass(TransitionDeclaration transitionDeclaration) {
        var containerClass = EcoreUtil2.getContainerOfType(transitionDeclaration, ClassDeclaration.class);
        if (transitionDeclaration.isAbstract() && containerClass != null && !containerClass.isAbstract()) {
            acceptError(
                    "Abstract transitions can only be declared in abstract classes.",
                    transitionDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.MEMBER_NOT_IN_ABSTRACT_CLASS);
        }
    }

    @Check
    public void abstractPropertyMustBeInAbstractClass(PropertyDeclaration propertyDeclaration) {
        var containerClass = EcoreUtil2.getContainerOfType(propertyDeclaration, ClassDeclaration.class);
        if (propertyDeclaration.isAbstract() && containerClass != null && !containerClass.isAbstract()) {
            acceptError(
                    "Abstract properties can only be declared in abstract classes.",
                    propertyDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.MEMBER_NOT_IN_ABSTRACT_CLASS);
        }
    }

    // an abstract member cannot redefine, so an anonymous one would shadow the concrete one of Anything
    @Check
    public void checkAnonymousAbstractMember(RedefinableDeclaration redefinableDeclaration) {
        if (NamingUtil.isAnonymous(redefinableDeclaration) && OxstsUtils.isMemberAbstract(redefinableDeclaration)) {
            acceptError(
                    "'" + NamingUtil.getName(redefinableDeclaration)
                            + "' cannot be abstract, since an abstract member cannot redefine the concrete one every class inherits.",
                    redefinableDeclaration,
                    OxstsIssueCodes.ANONYMOUS_ABSTRACT_MEMBER);
        }
    }

    @Check
    public void allInheritedAbstractMembersMustBeRealizedInNonAbstractClass(ClassDeclaration classDeclaration) {
        if (classDeclaration.isAbstract()) {
            return;
        }
        var abstractInheritedMembers = abstractMemberAnalysis.inheritedAbstractMembers(classDeclaration);
        if (abstractInheritedMembers.isEmpty()) {
            return;
        }
        var memberNames =
                abstractInheritedMembers.stream().map(NamingUtil::getName).toList();
        var message = "Class '"
                + NamingUtil.getName(classDeclaration)
                + "' must either be declared abstract or redefine abstract members: "
                + memberNames.stream()
                        .map(name -> {
                            return "'" + name + "'";
                        })
                        .collect(Collectors.joining(", "));
        acceptError(
                message,
                classDeclaration,
                OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                0,
                OxstsIssueCodes.ABSTRACT_CLASS_INHERITED_MEMBERS_NOT_REDEFINED,
                memberNames.toArray(String[]::new));
    }

    @Check
    public void checkAbstractFeaturesRealized(ClassDeclaration classDeclaration) {
        if (classDeclaration.isAbstract()) {
            return;
        }
        var unrealized = abstractMemberAnalysis.unrealizedAbstractFeatures(classDeclaration);
        if (unrealized.isEmpty()) {
            return;
        }
        var unrealizedNames = unrealized.stream()
                .map(feature -> {
                    return "'" + feature.getName() + "'";
                })
                .collect(Collectors.joining(", "));
        acceptError(
                "Class '"
                        + NamingUtil.getName(classDeclaration)
                        + "' must either be declared abstract or realize the abstract features "
                        + unrealizedNames
                        + ", redefining each as `contains` or `refers` or subsetting it.",
                classDeclaration,
                OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                0,
                OxstsIssueCodes.ABSTRACT_FEATURE_NOT_REALIZED);
    }

    @Check
    public void checkVerificationCaseNotAbstract(ClassDeclaration classDeclaration) {
        if (classDeclaration.isAbstract() && builtinAnnotationHandler.isVerificationCase(classDeclaration)) {
            acceptError(
                    "Abstract class '"
                            + NamingUtil.getName(classDeclaration)
                            + "' cannot be a verification case, which is instantiated as the root.",
                    classDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.ABSTRACT_VERIFICATION_CASE);
        }
    }

    // TODO: blocked while a feature block holds only features and cannot redefine a transition or property
    //    @Check
    //    public void
    // allInheritedAbstractMembersMustBeRealizedInNonAbstractFeature(FeatureDeclaration
    // featureDeclaration) {
    //        if (featureDeclaration.getKind() != FeatureKind.FEATURE) {
    //            var memberCollection =
    // domainMemberCollectionProvider.getMemberCollection(featureDeclaration);
    //            var abstractInheritedMembers = memberCollection.getDeclarations().stream()
    //                    .filter(OxstsUtils::isDeclarationAbstract)
    //                    .filter(m -> m.eContainer() != featureDeclaration)
    //                    .toList();
    //
    //            if (! abstractInheritedMembers.isEmpty()) {
    //                var message = "Feature '" + NamingUtil.getName(featureDeclaration) +
    //                        "' must either be declared abstract or redefine abstract members: " +
    //                        abstractInheritedMembers.stream().map(m -> "'" + NamingUtil.getName(m)
    // + "'").collect(Collectors.joining(", "));
    //
    //                acceptError(message, featureDeclaration,
    // OxstsPackage.Literals.NAMED_ELEMENT__NAME, 0,
    // ABSTRACT_FEATURE_INHERITED_MEMBERS_NOT_REDEFINED);
    //            }
    //        }
    //    }

    @Check
    public void checkSingleSupertype(ClassDeclaration classDeclaration) {
        var superTypes = classDeclaration.getSuperTypes();
        for (int i = 1; i < superTypes.size(); i++) {
            acceptError(
                    "Multiple inheritance is not supported; class '"
                            + NamingUtil.getName(classDeclaration)
                            + "' may extend only '"
                            + NamingUtil.getName(superTypes.getFirst())
                            + "', not also '"
                            + NamingUtil.getName(superTypes.get(i))
                            + "'.",
                    classDeclaration,
                    OxstsPackage.Literals.CLASS_DECLARATION__SUPER_TYPES,
                    i,
                    OxstsIssueCodes.MULTIPLE_INHERITANCE);
        }
    }

    @Check
    public void checkNoRedefinedDeclarations(RedefinableDeclaration redefinableDeclaration) {
        if (redefinableDeclaration.isRedefine()
                && redefinitionHandler.getRedefinedDeclaration(redefinableDeclaration) == null) {
            acceptError(
                    "No supertype declares a member named '" + NamingUtil.getName(redefinableDeclaration)
                            + "' to redefine.",
                    redefinableDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.REDEFINED_NOT_FOUND_ISSUE);
        }
    }

    @Check
    public void checkSingleRedefinitionPerInheritedMember(ClassDeclaration classDeclaration) {
        checkSingleRedefinitionPerInheritedMember(classDeclaration.getMembers());
    }

    @Check
    public void checkSingleRedefinitionPerInheritedMember(FeatureDeclaration featureDeclaration) {
        checkSingleRedefinitionPerInheritedMember(featureDeclaration.getInnerFeatures());
    }

    // the member collection keeps only the last redefinition of an inherited member
    private void checkSingleRedefinitionPerInheritedMember(List<? extends Declaration> members) {
        var redefinitions = new LinkedHashMap<RedefinableDeclaration, List<RedefinableDeclaration>>();
        for (var member : members) {
            if (!(member instanceof RedefinableDeclaration redefinable)) {
                continue;
            }
            var redefined = redefinitionHandler.getRedefinedDeclaration(redefinable);
            if (redefined != null) {
                redefinitions
                        .computeIfAbsent(redefined, ignored -> {
                            return new ArrayList<>();
                        })
                        .add(redefinable);
            }
        }
        for (var entry : redefinitions.entrySet()) {
            var redefiningNames = new LinkedHashSet<String>();
            for (var redefining : entry.getValue()) {
                redefiningNames.add("'" + NamingUtil.getName(redefining) + "'");
            }
            // members of one name are already a duplicate name
            if (redefiningNames.size() < 2) {
                continue;
            }
            var message = "Inherited '"
                    + NamingUtil.getName(entry.getKey())
                    + "' is redefined by "
                    + String.join(" and ", redefiningNames)
                    + ", and only the last redefinition takes effect.";
            for (var redefining : entry.getValue()) {
                acceptError(
                        message,
                        redefining,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        0,
                        OxstsIssueCodes.DUPLICATE_REDEFINITION);
            }
        }
    }

    @Check
    public void checkRedefinitionSignatureCompatible(RedefinableDeclaration declaration) {
        if (!declaration.isRedefine()) {
            return;
        }
        var inherited = redefinitionHandler.getRedefinedDeclaration(declaration);
        if (inherited == null) {
            return;
        }
        var declaredSpecification = typeSpecificationOf(declaration);
        var inheritedSpecification = typeSpecificationOf(inherited);
        if (declaredSpecification == null || inheritedSpecification == null) {
            return;
        }
        var declaredType = declaredType(declaration, declaredSpecification);
        var inheritedType = declaredType(inherited, inheritedSpecification);
        if (!typeCompatibility.isAssignable(inheritedType, declaredType, declaration)) {
            acceptError(
                    "Redefinition has type "
                            + formatType(declaredType)
                            + " which is not assignable to the inherited type "
                            + formatType(inheritedType)
                            + ".",
                    declaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkRedefinitionSignature(RedefinableDeclaration declaration) {
        if (!declaration.isRedefine() || !(declaration instanceof ParametricDeclaration parametricDeclaration)) {
            return;
        }
        if (!(redefinitionHandler.getRedefinedDeclaration(declaration)
                instanceof ParametricDeclaration inheritedParametricDeclaration)) {
            return;
        }
        var parameters = parametricDeclaration.getParameters();
        var inheritedParameters = inheritedParametricDeclaration.getParameters();
        if (parameters.size() != inheritedParameters.size()) {
            acceptError(
                    "Redefinition of '"
                            + NamingUtil.getName(declaration)
                            + "' takes "
                            + parameterCount(parameters.size())
                            + ", the inherited declaration takes "
                            + parameterCount(inheritedParameters.size())
                            + ".",
                    declaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.REDEFINITION_SIGNATURE_MISMATCH);
            return;
        }
        for (int i = 0; i < parameters.size(); i++) {
            var parameter = parameters.get(i);
            if (parameter.isStatic() != inheritedParameters.get(i).isStatic()) {
                acceptError(
                        "Parameter '"
                                + parameter.getName()
                                + "' of the redefinition of '"
                                + NamingUtil.getName(declaration)
                                + "' must "
                                + (inheritedParameters.get(i).isStatic() ? "" : "not ")
                                + "be static, as in the inherited declaration.",
                        parameter,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        0,
                        OxstsIssueCodes.REDEFINITION_SIGNATURE_MISMATCH);
            }
        }
    }

    // a parameter or a local variable may share the name of a member, which `self.` then reaches
    @Check
    public void checkShadowedNames(NamedElement namedElement) {
        if (namedElement instanceof RedefinableDeclaration redefinableDeclaration
                && redefinableDeclaration.isRedefine()) {
            return;
        }
        var name = NamingUtil.getName(namedElement);
        if (name == null || !(namedElement.eContainer() instanceof DomainDeclaration parentDomain)) {
            return;
        }
        List<Declaration> declarations =
                domainMemberCollectionProvider.getParentCollection(parentDomain).getDeclarations();
        if (declarations.stream().anyMatch(declaration -> {
            return name.equals(NamingUtil.getName(declaration));
        })) {
            acceptWarning(
                    "Name shadows another element.",
                    namedElement,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.ELEMENT_SHADOWED);
        }
    }

    private static String parameterCount(int count) {
        return count == 1 ? "1 parameter" : count + " parameters";
    }

    private TypeSpecification typeSpecificationOf(RedefinableDeclaration declaration) {
        return switch (declaration) {
            case VariableDeclaration variable -> variable.getTypeSpecification();
            case FeatureDeclaration feature -> feature.getTypeSpecification();
            case PropertyDeclaration property -> propertyTypeHandler.getPropertyReturnType(property);
            default -> null;
        };
    }
}
