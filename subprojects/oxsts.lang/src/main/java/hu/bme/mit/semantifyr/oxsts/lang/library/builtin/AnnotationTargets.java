/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.library.builtin;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AnnotationDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;

public class AnnotationTargets {

    public enum Target {
        CLASS("classes"),
        TRANSITION("transitions"),
        CONTAINMENT_FEATURE("containment features"),
        VARIABLE("variables"),
        ;

        private final String plural;

        Target(String plural) {
            this.plural = plural;
        }

        public String plural() {
            return plural;
        }

        public boolean accepts(EObject annotated) {
            return switch (this) {
                case CLASS -> annotated instanceof ClassDeclaration;
                case TRANSITION -> annotated instanceof TransitionDeclaration;
                case CONTAINMENT_FEATURE ->
                    annotated instanceof FeatureDeclaration feature && feature.getKind() == FeatureKind.CONTAINMENT;
                case VARIABLE -> annotated instanceof VariableDeclaration;
            };
        }
    }

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    // null for an annotation that may go anywhere
    public Target targetOf(AnnotationDeclaration declaration) {
        if (declaration == builtinSymbolResolver.verificationCaseAnnotation(declaration)
                || declaration == builtinSymbolResolver.tagAnnotation(declaration)) {
            return Target.CLASS;
        }
        if (declaration == builtinSymbolResolver.traceAnnotation(declaration)) {
            return Target.TRANSITION;
        }
        if (declaration == builtinSymbolResolver.sharedAnnotation(declaration)) {
            return Target.CONTAINMENT_FEATURE;
        }
        if (declaration == builtinSymbolResolver.controlAnnotation(declaration)
                || declaration == builtinSymbolResolver.nonOptimizableAnnotation(declaration)) {
            return Target.VARIABLE;
        }
        return null;
    }
}
