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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AnnotationDeclaration;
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
            class Item {
            }
            class Case {
                contains item: Item
                refers other: Item[0..1]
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
    void aBuiltinAnnotationHasTheTargetsItsLibraryDeclaresAndAUserAnnotationWithoutOneHasNone() {
        var step = parsedPackage.classByName("Case").namedTransition("step").eObject();
        var trace = EcoreUtil2.eAllOfType(step, Annotation.class).getFirst().getDeclaration();
        var note = (AnnotationDeclaration)
                parsedPackage.getOxstsPackage().getDeclarations().getFirst();

        assertThat(annotationTargets.targetsOf(trace)).containsExactly(Target.TRANSITION, Target.PROPERTY);
        assertThat(annotationTargets.targetsOf(note)).isEmpty();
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
        assertThat(Target.PROPERTY.accepts(positive)).isTrue();
        assertThat(Target.PROPERTY.accepts(step)).isFalse();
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
