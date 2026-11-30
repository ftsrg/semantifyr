/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.library.builtin;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EnumLiteralEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AnnotationDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.util.Tuples;

// An annotation's target is the `DeclarationKind` its `@Target` names in the library.
public class AnnotationTargets {

    private static final String CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.library.builtin.AnnotationTargets.CACHE_KEY";

    public enum Target {
        CLASS("classes"),
        TRANSITION("transitions"),
        CONTAINMENT_FEATURE("containment features"),
        VARIABLE("variables"),
        ANNOTATION("annotations"),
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
                case ANNOTATION -> annotated instanceof AnnotationDeclaration;
            };
        }
    }

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private ConstantExpressionEvaluatorProvider constantExpressionEvaluatorProvider;

    // null for an annotation that may go anywhere
    public Target targetOf(AnnotationDeclaration declaration) {
        return cache.get(Tuples.create(CACHE_KEY, declaration), declaration.eResource(), () -> {
            return computeTargetOf(declaration);
        });
    }

    private Target computeTargetOf(AnnotationDeclaration declaration) {
        var target = OxstsUtils.getAnnotation(declaration, builtinSymbolResolver.targetAnnotation(declaration));
        if (target == null) {
            return null;
        }
        var kind = OxstsUtils.getAnnotationValue(target, builtinSymbolResolver.targetAnnotationKind(declaration));
        if (kind == null) {
            return null;
        }
        try {
            if (constantExpressionEvaluatorProvider.evaluate(kind) instanceof EnumLiteralEvaluation(var literal)) {
                return switch (literal.getName()) {
                    case "Class" -> Target.CLASS;
                    case "Transition" -> Target.TRANSITION;
                    case "ContainmentFeature" -> Target.CONTAINMENT_FEATURE;
                    case "Variable" -> Target.VARIABLE;
                    case "Annotation" -> Target.ANNOTATION;
                    default -> throw new IllegalStateException("Unknown declaration kind " + literal.getName());
                };
            }
        } catch (EvaluationFailureException e) {
            // an argument that is no constant carries its own diagnostic
        }
        return null;
    }
}
