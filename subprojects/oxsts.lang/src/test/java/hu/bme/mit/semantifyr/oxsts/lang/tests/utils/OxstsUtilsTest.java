/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.utils;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import java.util.List;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class OxstsUtilsTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void thePrimaryOfAWrittenIndexingOrNavigationIsWrittenButNotTheIndex() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Point {
                var x: int := 0
            }
            class Holder {
                var values: int[2] := [0, 0]
                var points: Point[2] := [Point { x = 0 }, Point { x = 0 }]
                var position: Point := Point { x = 0 }
                var index: int := 0
                redefine tran {
                    values[index] := 1
                    position.x := 1
                    havoc(points[index].x)
                }
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var assignments = EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), AssignmentOperation.class);
        var slotWrite = (IndexingSuffixExpression) assignments.get(0).getReference();
        var fieldWrite = (NavigationSuffixExpression) assignments.get(1).getReference();
        var havocked = (NavigationSuffixExpression)
                EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), HavocOperation.class)
                        .getFirst()
                        .getReference();
        var havockedSlot = (IndexingSuffixExpression) havocked.getPrimary();

        assertWritten(List.of(slotWrite, slotWrite.getPrimary(), fieldWrite.getPrimary(), havockedSlot.getPrimary()));
        assertNotWritten(List.of(
                slotWrite.getIndex(),
                havockedSlot.getIndex(),
                assignments.get(0).getExpression()));
    }

    private static void assertWritten(List<Expression> expressions) {
        assertThat(expressions).allSatisfy(expression -> {
            assertThat(OxstsUtils.isWriteExpression(expression)).isTrue();
        });
    }

    private static void assertNotWritten(List<Expression> expressions) {
        assertThat(expressions).allSatisfy(expression -> {
            assertThat(OxstsUtils.isWriteExpression(expression)).isFalse();
        });
    }
}
