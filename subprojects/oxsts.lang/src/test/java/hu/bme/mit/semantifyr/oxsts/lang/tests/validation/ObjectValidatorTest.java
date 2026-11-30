/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import org.eclipse.emf.ecore.EValidator;
import org.eclipse.emf.ecore.util.Diagnostician;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.junit.jupiter.api.Test;

// The parser reports what a text leaves out, EMF's object validator what the grammar lets a model leave out.
@InjectWithOxsts
public class ObjectValidatorTest {

    @Inject
    private ParseHelper<OxstsModelPackage> parseHelper;

    @Test
    void aRequiredFeatureLeftUnsetWithoutASyntaxErrorIsReported() throws Exception {
        var oxstsPackage = parseHelper.parse("""
            package test
            class Counter {
                var count: int := 0
                redefine tran {
                    count := 1
                }
            }
            """);
        assertThat(oxstsPackage.eResource().getErrors()).isEmpty();
        var assignment =
                EcoreUtil2.eAllOfType(oxstsPackage, AssignmentOperation.class).getFirst();
        assignment.setExpression(null);

        var diagnostic = Diagnostician.INSTANCE.validate(assignment);

        assertThat(diagnostic.getChildren()).anySatisfy(child -> {
            assertThat(child.getSource()).isEqualTo(EValidator.class.getPackageName());
            assertThat(child.getMessage()).contains("'expression'");
        });
    }
}
