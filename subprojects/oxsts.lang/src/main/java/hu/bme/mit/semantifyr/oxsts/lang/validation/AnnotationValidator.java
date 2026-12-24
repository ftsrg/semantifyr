/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.AnnotationTargets;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Annotation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AnnotationContainer;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator;
import java.util.Set;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class AnnotationValidator extends ArgumentListValidator {

    @Inject
    private AnnotationTargets annotationTargets;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private BuiltinAnnotationHandler builtinAnnotationHandler;

    @Check
    public void checkAnnotationArgumentCount(Annotation annotation) {
        var declaration = annotation.getDeclaration();
        if (declaration != null && !declaration.eIsProxy()) {
            var arguments = annotation.getArguments();
            var parameters = declaration.getParameters();
            checkArgumentCount(
                    argumentBinder.bind(arguments, parameters), arguments.size(), parameters.size(), annotation);
        }
    }

    @Check
    public void checkAnnotationArgumentBindings(Annotation annotation) {
        var declaration = annotation.getDeclaration();
        if (declaration != null && !declaration.eIsProxy()) {
            checkArgumentBindings(argumentBinder.bind(annotation.getArguments(), declaration.getParameters()));
        }
    }

    @Check
    public void checkAnnotationArgumentTypes(Annotation annotation) {
        var declaration = annotation.getDeclaration();
        if (declaration != null && !declaration.eIsProxy()) {
            var parameters = declaration.getParameters();
            checkArgumentTypes(argumentBinder.bind(annotation.getArguments(), parameters), parameters);
        }
    }

    @Check
    public void checkAnnotationTarget(Annotation annotation) {
        var declaration = annotation.getDeclaration();
        if (declaration == null
                || declaration.eIsProxy()
                || !(annotation.eContainer() instanceof AnnotationContainer container)) {
            return;
        }
        var targets = annotationTargets.targetsOf(declaration);
        var annotated = container.eContainer();
        if (!targets.isEmpty()
                && targets.stream().noneMatch(target -> {
                    return target.accepts(annotated);
                })) {
            acceptError(
                    "@" + declaration.getName() + " applies to " + pluralsOf(targets)
                            + " only, so here it has no effect.",
                    annotation,
                    OxstsPackage.Literals.ANNOTATION__DECLARATION,
                    0,
                    OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET);
        }
    }

    @Check
    public void checkObservedPropertyTarget(Annotation annotation) {
        if (annotation.getDeclaration() != builtinSymbolResolver.traceAnnotation(annotation)
                || !(annotation.eContainer() instanceof AnnotationContainer container)
                || !(container.eContainer() instanceof PropertyDeclaration property)) {
            return;
        }
        if (NamingUtil.isAnonymous(property) || !property.getParameters().isEmpty()) {
            acceptError(
                    "@Trace observes a named property without parameters, which has one value in each state.",
                    annotation,
                    OxstsPackage.Literals.ANNOTATION__DECLARATION,
                    0,
                    OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET);
        }
    }

    @Check
    public void checkObservedPropertyValue(PropertyDeclaration property) {
        if (NamingUtil.isAnonymous(property)
                || !property.getParameters().isEmpty()
                || property.getReturnType() == null
                || !builtinAnnotationHandler.isPropertyTraced(property)) {
            return;
        }
        var type = declaredType(property, property.getReturnType());
        var range = type.getRange();
        if (type.getDomain() instanceof RecordDeclaration || range != null && range.getUpperBound() > 1) {
            acceptError(
                    "An observed property returns one value that is not a record, since the trace records it in a variable.",
                    property.getReturnType(),
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
        if (property.getExpression() instanceof TemporalOperator) {
            acceptError(
                    "An observed property has a value in each state, which a temporal property has not.",
                    property.getExpression(),
                    OxstsIssueCodes.MISPLACED_TEMPORAL_OPERATOR);
        }
    }

    private static String pluralsOf(Set<AnnotationTargets.Target> targets) {
        var plurals = targets.stream().map(AnnotationTargets.Target::plural).toList();
        if (plurals.size() < 3) {
            return String.join(" and ", plurals);
        }
        return String.join(", ", plurals.subList(0, plurals.size() - 1)) + ", and " + plurals.getLast();
    }
}
