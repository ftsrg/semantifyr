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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import java.util.List;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class OxstsUtilsTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ParseHelper<InlinedOxsts> inlinedParseHelper;

    @Test
    void onlyTheTargetIsWrittenAndItsPrimariesArePrimariesOfAWrittenExpression() {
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
        var written = List.<Expression>of(slotWrite, fieldWrite, havocked);
        var primaries =
                List.of(slotWrite.getPrimary(), fieldWrite.getPrimary(), havockedSlot, havockedSlot.getPrimary());
        var neither = List.of(
                slotWrite.getIndex(),
                havockedSlot.getIndex(),
                assignments.get(0).getExpression());

        assertThat(written).allSatisfy(expression -> {
            assertThat(OxstsUtils.isWriteExpression(expression)).isTrue();
            assertThat(OxstsUtils.isPrimaryOfWrittenExpression(expression)).isFalse();
        });
        assertThat(primaries).allSatisfy(expression -> {
            assertThat(OxstsUtils.isWriteExpression(expression)).isFalse();
            assertThat(OxstsUtils.isPrimaryOfWrittenExpression(expression)).isTrue();
        });
        assertThat(neither).allSatisfy(expression -> {
            assertThat(OxstsUtils.isWriteExpression(expression)).isFalse();
            assertThat(OxstsUtils.isPrimaryOfWrittenExpression(expression)).isFalse();
        });
    }

    @Test
    void theEnumsUsedInAnInlinedModelAreThoseTypingAVariableOrHoldingAReferencedLiteral() throws Exception {
        var parsedPackage = parseHelper.parse("""
            package test
            enum Color {
                Red,
                Green,
            }
            enum Mode {
                On,
                Off,
            }
            enum Unused {
                Nothing,
            }
            """);
        var inlinedOxsts = inlinedParseHelper.parse(
                """
            inlined oxsts of semantifyr::Anything
            var color : test::Color := test::Color::Red

            init {
            }

            tran {
                assume(test::Mode::On == test::Mode::On)
            }

            prop {
                AG true
            }
            """, parsedPackage.getOxstsPackage().eResource().getResourceSet());

        assertThat(OxstsUtils.getEnumsUsedIn(inlinedOxsts))
                .extracting(NamedElement::getName)
                .containsExactlyInAnyOrder("Color", "Mode");
    }

    @Test
    void theWrittenReferenceOfAnAssignmentAndOfAHavocIsTheirTarget() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    value := 1
                    havoc(value)
                }
            }
            """);
        var assignment = EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), AssignmentOperation.class)
                .getFirst();
        var havoc = EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), HavocOperation.class)
                .getFirst();

        assertThat(OxstsUtils.getWrittenReferenceOf(assignment)).isSameAs(assignment.getReference());
        assertThat(OxstsUtils.getWrittenReferenceOf(havoc)).isSameAs(havoc.getReference());
    }

    @Test
    void anAbsenceOrPresenceTestComparesACallWithNothingByEqualityOrInequalityOnEitherSide() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                refers next: Node[0..1]
            }
            pred loose(node: Node) {
                Node(node)
                next(node) == nothing
                nothing != next(node)
                next(node) == node
                next(node) < nothing
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var comparisons = EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), PatternComparison.class);

        assertThat(OxstsUtils.absenceTestedAtomOrNull(comparisons.get(0)))
                .isSameAs(comparisons.get(0).getLeft());
        assertThat(OxstsUtils.absenceTestedAtomOrNull(comparisons.get(1)))
                .isSameAs(comparisons.get(1).getRight());
        assertThat(OxstsUtils.absenceTestedAtomOrNull(comparisons.get(2))).isNull();
        assertThat(OxstsUtils.absenceTestedAtomOrNull(comparisons.get(3))).isNull();
    }

    @Test
    void aVariableIsReferencedInDocumentOrderAcrossNestedCallsAndAnUnderscoreByItsOneUse() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                refers next: Node[0..*]
            }
            pred stuck(source: Node) {
                next(source, middle)
                !next(middle, _)
                next(middle, source)
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var references = EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), PatternVariableReference.class);
        var middle = (PatternVariable) references.get(1).getVariable();
        var underscore = (PatternVariable) references.get(3).getVariable();

        assertThat(OxstsUtils.referencesTo(middle))
                .containsExactly(references.get(1), references.get(2), references.get(4));
        assertThat(OxstsUtils.referencesTo(underscore)).containsExactly(references.get(3));
    }
}
