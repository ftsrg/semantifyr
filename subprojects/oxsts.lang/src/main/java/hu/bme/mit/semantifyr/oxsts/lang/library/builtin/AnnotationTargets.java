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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import java.util.EnumSet;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.util.Tuples;

public class AnnotationTargets {

    private static final String CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.library.builtin.AnnotationTargets.CACHE_KEY";

    public enum Target {
        CLASS("classes"),
        TRANSITION("transitions"),
        PROPERTY("properties"),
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
                case PROPERTY -> annotated instanceof PropertyDeclaration;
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

    public Set<Target> targetsOf(AnnotationDeclaration declaration) {
        return cache.get(Tuples.create(CACHE_KEY, declaration), declaration.eResource(), () -> {
            return computeTargetsOf(declaration);
        });
    }

    private Set<Target> computeTargetsOf(AnnotationDeclaration declaration) {
        var targets = EnumSet.noneOf(Target.class);
        var annotations = OxstsUtils.getAnnotations(declaration, builtinSymbolResolver.targetAnnotation(declaration));
        if (annotations == null) {
            return targets;
        }
        var kindParameter = builtinSymbolResolver.targetAnnotationKind(declaration);
        annotations.forEach(annotation -> {
            var target = targetOf(OxstsUtils.getAnnotationValue(annotation, kindParameter));
            if (target != null) {
                targets.add(target);
            }
        });
        return targets;
    }

    private Target targetOf(Expression kind) {
        if (kind == null) {
            return null;
        }
        try {
            if (constantExpressionEvaluatorProvider.evaluate(kind) instanceof EnumLiteralEvaluation(var literal)) {
                return switch (literal.getName()) {
                    case "Class" -> Target.CLASS;
                    case "Transition" -> Target.TRANSITION;
                    case "Property" -> Target.PROPERTY;
                    case "ContainmentFeature" -> Target.CONTAINMENT_FEATURE;
                    case "Variable" -> Target.VARIABLE;
                    case "Annotation" -> Target.ANNOTATION;
                    default -> throw new IllegalStateException("Unknown declaration kind " + literal.getName());
                };
            }
        } catch (EvaluationFailureException _) {
            // a non-constant argument has its own diagnostic
        }
        return null;
    }
}
