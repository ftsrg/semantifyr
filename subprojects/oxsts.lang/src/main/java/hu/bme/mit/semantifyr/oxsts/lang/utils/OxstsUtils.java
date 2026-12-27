/*
 * SPDX-FileCopyrightText: 2023-2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.utils;

import com.google.common.collect.Iterators;
import com.google.common.collect.Lists;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.*;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;

public class OxstsUtils {
    private OxstsUtils() {
        throw new IllegalStateException("This is a static utility class and should not be instantiated directly");
    }

    public static boolean isConstantLiteralFalse(Expression expression) {
        if (expression instanceof LiteralBoolean literalBoolean) {
            return !literalBoolean.isValue();
        }

        return false;
    }

    public static boolean isConstantLiteralTrue(Expression expression) {
        if (expression instanceof LiteralBoolean literalBoolean) {
            return literalBoolean.isValue();
        }

        return false;
    }

    public static boolean isSimpleExpression(Expression expression) {
        return expression instanceof LiteralBoolean
                || expression instanceof LiteralInteger
                || expression instanceof LiteralNothing
                || expression instanceof LiteralReal
                || expression instanceof LiteralString
                || (expression instanceof ElementReference elementReference
                        && elementReference.getElement() instanceof EnumLiteral);
    }

    public static boolean isGlobalFeature(EObject element) {
        return element instanceof FeatureDeclaration featureDeclaration
                && featureDeclaration.eContainer() instanceof OxstsModelPackage;
    }

    public static boolean isLoopVariable(EObject element) {
        var container = element.eContainer();

        if (container instanceof AbstractForOperation forOperation) {
            return forOperation.getLoopVariable() == element;
        }

        return false;
    }

    public static boolean isLocalVariable(EObject element) {
        return element instanceof LocalVarDeclarationOperation;
    }

    public static boolean isReferenceContextual(ElementReference elementReference) {
        var element = elementReference.getElement();

        return isElementContextual(element);
    }

    public static boolean isElementRedefinable(Element element) {
        return element instanceof RedefinableDeclaration && !isGlobalFeature(element);
    }

    public static boolean isElementContextual(Element element) {
        if (isLoopVariable(element) || isLocalVariable(element) || isGlobalFeature(element)) {
            return false;
        }

        return element instanceof FeatureDeclaration
                || element instanceof VariableDeclaration
                || element instanceof PropertyDeclaration
                || element instanceof TransitionDeclaration;
    }

    public static List<? extends Declaration> getDirectMembers(Declaration declaration) {
        return switch (declaration) {
            case InlinedOxsts decl -> getDirectMembers(decl);
            case RecordDeclaration decl -> getDirectMembers(decl);
            case ClassDeclaration decl -> getDirectMembers(decl);
            case FeatureDeclaration decl -> getDirectMembers(decl);
            default -> List.of();
        };
    }

    public static List<FeatureDeclaration> getGlobalFeatures(EObject context) {
        var resourceSet = context.eResource().getResourceSet();

        var globalFeatures = resourceSet.getResources().stream()
                .flatMap(r -> Stream.of(r.getContents().getFirst()))
                .filter(e -> e instanceof OxstsModelPackage)
                .map(e -> (OxstsModelPackage) e)
                .flatMap(p -> p.getDeclarations().stream())
                .filter(e -> e instanceof FeatureDeclaration)
                .map(e -> (FeatureDeclaration) e);

        return globalFeatures.toList();
    }

    public static List<? extends Declaration> getDirectMembers(InlinedOxsts inlinedOxsts) {
        var elements = new ArrayList<Declaration>(inlinedOxsts.getVariables());

        if (inlinedOxsts.getRootFeature() != null) {
            elements.add(inlinedOxsts.getRootFeature());
        }

        elements.addAll(getGlobalFeatures(inlinedOxsts));

        return elements;
    }

    public static List<? extends Declaration> getDirectMembers(RecordDeclaration declaration) {
        return declaration.getMembers();
    }

    public static List<? extends Declaration> getDirectMembers(ClassDeclaration declaration) {
        return declaration.getMembers();
    }

    public static List<? extends Declaration> getDirectMembers(FeatureDeclaration declaration) {
        return declaration.getInnerFeatures();
    }

    public static boolean isAnnotatedWith(AnnotatedElement element, AnnotationDeclaration annotationDeclaration) {
        var annotationContainer = element.getAnnotation();

        if (annotationContainer == null) {
            return false;
        }

        return annotationContainer.getAnnotations().stream().anyMatch(a -> a.getDeclaration() == annotationDeclaration);
    }

    public static Annotation getAnnotation(AnnotatedElement element, AnnotationDeclaration annotationDeclaration) {
        var annotationContainer = element.getAnnotation();

        if (annotationContainer == null) {
            return null;
        }

        return annotationContainer.getAnnotations().stream()
                .filter(a -> a.getDeclaration() == annotationDeclaration)
                .findFirst()
                .orElse(null);
    }

    public static Stream<Annotation> getAnnotations(
            AnnotatedElement element, AnnotationDeclaration annotationDeclaration) {
        var annotationContainer = element.getAnnotation();

        if (annotationContainer == null) {
            return null;
        }

        return annotationContainer.getAnnotations().stream().filter(a -> a.getDeclaration() == annotationDeclaration);
    }

    public static Expression getAnnotationValue(Annotation annotation, ParameterDeclaration parameterDeclaration) {
        var position = annotation.getDeclaration().getParameters().indexOf(parameterDeclaration);
        var argument = getArgumentFor(annotation.getArguments(), parameterDeclaration, position);
        if (argument == null) {
            return null;
        }
        return argument.getExpression();
    }

    // by name, so a call resolved against a base declaration binds the redefinition's parameters too
    public static Argument getArgumentFor(List<Argument> arguments, ParameterDeclaration parameter, int position) {
        for (var argument : arguments) {
            var named = argument.getParameter();
            if (named != null && !named.eIsProxy() && Objects.equals(named.getName(), parameter.getName())) {
                return argument;
            }
        }
        if (position < 0 || position >= arguments.size()) {
            return null;
        }
        for (var index = 0; index <= position; index++) {
            if (arguments.get(index).getParameter() != null) {
                return null;
            }
        }
        return arguments.get(position);
    }

    public static boolean isWriteExpression(Expression expression) {
        return expression.eContainmentFeature() == OxstsPackage.Literals.ASSIGNMENT_OPERATION__REFERENCE
                || expression.eContainmentFeature() == OxstsPackage.Literals.HAVOC_OPERATION__REFERENCE;
    }

    public static boolean isPure(Expression expression) {
        return !isWriteExpression(expression);
    }

    public static boolean structurallyEquals(Expression expression, Expression other) {
        return EcoreUtil.equals(expression, other);
    }

    public static boolean isPrimaryOfWrittenExpression(Expression expression) {
        return expression.eContainer() instanceof PostfixUnaryExpression postfix
                && postfix.getPrimary() == expression
                && (isWriteExpression(postfix) || isPrimaryOfWrittenExpression(postfix));
    }

    public static Expression getWrittenReferenceOf(Operation operation) {
        if (operation instanceof AssignmentOperation assignmentOperation) {
            return assignmentOperation.getReference();
        }
        if (operation instanceof HavocOperation havocOperation) {
            return havocOperation.getReference();
        }
        throw new IllegalStateException(
                "Unexpected write operation: " + operation.getClass().getSimpleName());
    }

    public static List<EnumDeclaration> getEnumsUsedIn(InlinedOxsts inlinedOxsts) {
        var enums = new LinkedHashSet<EnumDeclaration>();
        inlinedOxsts.eAllContents().forEachRemaining(element -> {
            var used = switch (element) {
                case VariableDeclaration variable
                when variable.getTypeSpecification() != null ->
                    variable.getTypeSpecification().getDomain();
                case ElementReference reference
                when reference.getElement() != null -> reference.getElement().eContainer();
                default -> null;
            };
            if (used instanceof EnumDeclaration enumDeclaration) {
                enums.add(enumDeclaration);
            }
        });
        return List.copyOf(enums);
    }

    public static boolean namesUnresolvedElement(Expression expression) {
        return EcoreUtil2.eAllOfType(expression, ElementReference.class).stream()
                        .anyMatch(reference -> {
                            return reference.getElement() == null
                                    || reference.getElement().eIsProxy();
                        })
                || EcoreUtil2.eAllOfType(expression, NavigationSuffixExpression.class).stream()
                        .anyMatch(navigation -> {
                            return navigation.getMember() == null
                                    || navigation.getMember().eIsProxy();
                        });
    }

    public static boolean isClassLevelVariable(EObject element) {
        return element instanceof VariableDeclaration
                && (element.eContainer() instanceof ClassDeclaration || element.eContainer() instanceof InlinedOxsts);
    }

    public static VariableDeclaration requireVariableReference(EObject expression) {
        if (!(expression instanceof ElementReference elementReference)) {
            throw new IllegalStateException("Expected a variable reference, got "
                    + (expression == null ? "null" : expression.getClass().getSimpleName()));
        }
        var element = elementReference.getElement();
        if (!(element instanceof VariableDeclaration variableDeclaration)) {
            throw new IllegalStateException("Expected a variable reference, got "
                    + (element == null ? "null" : element.getClass().getSimpleName()));
        }
        return variableDeclaration;
    }

    public static boolean isCallable(Element declaration) {
        return declaration instanceof TransitionDeclaration
                || declaration instanceof PropertyDeclaration
                || declaration instanceof PatternDeclaration;
    }

    public static boolean isInstanceFeature(FeatureDeclaration featureDeclaration) {
        return featureDeclaration.getTypeSpecification().getDomain() instanceof ClassDeclaration;
    }

    public static boolean isTypedByData(FeatureDeclaration featureDeclaration) {
        return featureDeclaration.getTypeSpecification().getDomain() instanceof DataTypeDeclaration
                || featureDeclaration.getTypeSpecification().getDomain() instanceof EnumDeclaration
                || featureDeclaration.getTypeSpecification().getDomain() instanceof RecordDeclaration;
    }

    public static boolean isMemberAbstract(Declaration declaration) {
        //        if (declaration instanceof FeatureDeclaration featureDeclaration) {
        //            return featureDeclaration.getKind() == FeatureKind.FEATURE;
        //        }
        if (declaration instanceof PropertyDeclaration propertyDeclaration) {
            return propertyDeclaration.isAbstract();
        }
        if (declaration instanceof TransitionDeclaration transitionDeclaration) {
            return transitionDeclaration.isAbstract();
        }
        return false;
    }

    public static boolean isDeclarationAbstract(Declaration declaration) {
        if (declaration instanceof ClassDeclaration classDeclaration) {
            return classDeclaration.isAbstract();
        }

        return isMemberAbstract(declaration);
    }

    public static <T extends EObject> List<T> getAllContentsOfType(ResourceSet resourceSet, Class<T> type) {
        return Lists.newArrayList(Iterators.filter(resourceSet.getAllContents(), type));
    }

    public static boolean isDerivedByPattern(FeatureDeclaration feature) {
        return !feature.getBodies().isEmpty();
    }

    public static boolean isDefinedByPattern(PatternDefinition definition) {
        return definition instanceof PatternDeclaration
                || definition instanceof FeatureDeclaration feature && isDerivedByPattern(feature);
    }

    public static boolean isReported(PatternDeclaration pattern) {
        return pattern.isError() || pattern.isWarning();
    }

    public static boolean isClassMember(PatternDefinition definition) {
        return definition.eContainer() instanceof ClassDeclaration;
    }

    public static boolean isTerm(PatternAtom atom) {
        return !(atom.eContainer() instanceof Conjunction)
                && atom.eContainingFeature() != OxstsPackage.Literals.PATTERN_AGGREGATION__ATOM;
    }

    public static boolean isNothing(PatternExpression expression) {
        return expression instanceof PatternConstant constant && constant.getValue() instanceof LiteralNothing;
    }

    public static PatternAtom absenceTestedAtomOrNull(PatternComparison comparison) {
        if (comparison.getOp() != ComparisonOp.EQ && comparison.getOp() != ComparisonOp.NOT_EQ) {
            return null;
        }
        if (isNothing(comparison.getRight()) && comparison.getLeft() instanceof PatternAtom atom) {
            return atom;
        }
        if (isNothing(comparison.getLeft()) && comparison.getRight() instanceof PatternAtom atom) {
            return atom;
        }
        return null;
    }

    public static List<NamedElement> getPatternParameters(PatternDefinition definition) {
        var parameters = new ArrayList<NamedElement>();
        if (definition.getSelfVariable() != null) {
            parameters.add(definition.getSelfVariable());
        }
        if (definition instanceof FeatureDeclaration feature) {
            parameters.add(feature);
        } else if (definition instanceof PatternDeclaration pattern) {
            parameters.addAll(pattern.getParameters());
        }
        return parameters;
    }

    public static boolean isSingleton(PatternVariableReference reference) {
        return reference.getSingletonVariable() != null;
    }

    public static boolean isImplicitVariable(EObject element) {
        return element instanceof PatternVariable && element.eContainer() instanceof PatternQuantifier;
    }

    public static boolean isSingletonVariable(EObject element) {
        return element instanceof PatternVariable && element.eContainer() instanceof PatternVariableReference;
    }

    public static boolean isSelfVariable(EObject element) {
        return element instanceof PatternVariable && element.eContainer() instanceof PatternDefinition;
    }

    public static List<PatternVariableReference> referencesTo(PatternVariable variable) {
        if (variable.eContainer() instanceof PatternVariableReference singleton) {
            return List.of(singleton);
        }
        if (variable.eContainer() == null) {
            return List.of();
        }
        return EcoreUtil2.eAllOfType(variable.eContainer(), PatternVariableReference.class).stream()
                .filter(reference -> {
                    return reference.getVariable() == variable;
                })
                .toList();
    }
}
