/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.library.builtin;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.AnnotationTargets;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.AnnotationTargets.Target;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Annotation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class AnnotationTargetsTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private AnnotationTargets annotationTargets;

    private WrappedOxstsPackage parsedPackage;

    @BeforeEach
    void parseCase() {
        parsedPackage = parseHelper.parse("""
            package test
            annotation Note
            @Target(DeclarationKind::Variable)
            annotation Counter
            class Item {
            }
            @VerificationCase
            @Tag("slow")
            @Note
            class Case {
                @Shared
                contains item: Item
                refers other: Item[0..1]
                @Control
                @NonOptimizable
                @Counter
                var count: int := 0
                @Trace
                tran step() {
                    count := count + 1
                }
                prop positive(): bool {
                    return count > 0
                }
            }
            """);
        parsedPackage.assertNoResourceErrors();
    }

    @Test
    void eachBuiltinAnnotationHasItsTargetAndAUserAnnotationHasNone() {
        var targets = EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), Annotation.class).stream()
                .filter(annotation -> {
                    return annotation.eContainer().eContainer() instanceof ClassDeclaration
                            || annotation.eContainer().eContainer() instanceof Declaration member
                                    && member.eContainer() instanceof ClassDeclaration;
                })
                .map(annotation -> {
                    var declaration = annotation.getDeclaration();
                    return declaration.getName() + "=" + annotationTargets.targetOf(declaration);
                })
                .toList();

        assertThat(targets)
                .containsExactly(
                        "VerificationCase=CLASS",
                        "Tag=CLASS",
                        "Note=null",
                        "Shared=CONTAINMENT_FEATURE",
                        "Control=VARIABLE",
                        "NonOptimizable=VARIABLE",
                        "Counter=VARIABLE",
                        "Trace=TRANSITION");
    }

    @Test
    void eachTargetAcceptsOnlyItsKindOfElement() {
        var wrappedCase = parsedPackage.classByName("Case");
        var caseClass = wrappedCase.eObject();
        var item = wrappedCase.featureByName("item").eObject();
        var other = wrappedCase.featureByName("other").eObject();
        var count = wrappedCase.variableByName("count").eObject();
        var step = wrappedCase.namedTransition("step").eObject();
        var positive = wrappedCase.namedProperty("positive").eObject();

        assertThat(Target.CLASS.accepts(caseClass)).isTrue();
        assertThat(Target.CLASS.accepts(count)).isFalse();
        assertThat(Target.TRANSITION.accepts(step)).isTrue();
        assertThat(Target.TRANSITION.accepts(positive)).isFalse();
        assertThat(Target.CONTAINMENT_FEATURE.accepts(item)).isTrue();
        assertThat(Target.CONTAINMENT_FEATURE.accepts(other)).isFalse();
        assertThat(Target.VARIABLE.accepts(count)).isTrue();
        assertThat(Target.VARIABLE.accepts(caseClass)).isFalse();
        assertThat(Target.ANNOTATION.accepts(
                        parsedPackage.getOxstsPackage().getDeclarations().getFirst()))
                .isTrue();
        assertThat(Target.ANNOTATION.accepts(caseClass)).isFalse();
    }
}
