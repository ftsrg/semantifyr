/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.AnnotationTargets;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Annotation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AnnotationContainer;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class AnnotationValidator extends ArgumentListValidator {

    @Inject
    private AnnotationTargets annotationTargets;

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
        var target = annotationTargets.targetOf(declaration);
        if (target != null && !target.accepts(container.eContainer())) {
            acceptError(
                    "@" + declaration.getName() + " applies to " + target.plural() + " only, so here it has no effect.",
                    annotation,
                    OxstsPackage.Literals.ANNOTATION__DECLARATION,
                    0,
                    OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET);
        }
    }
}
