/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics.write;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.write.WriteTargetAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class WriteTargetAnalysisTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private WriteTargetAnalysis writeTargetAnalysis;

    private WrappedOxstsPackage parsedPackage;

    @BeforeEach
    void parseHolder() {
        parsedPackage = parseHelper.parse("""
            package test
            record Point {
                var x: int := 0
            }
            class Worker {
                var done: bool := false
            }
            class Holder {
                contains workers: Worker[2]
                var position: Point := Point { x = 0 }
                var points: Point[2] := [Point { x = 0 }, Point { x = 0 }]
                var values: int[2] := [0, 0]
                var count: int := 0
                tran move(point: Point) {
                    point.x := 1
                }
                redefine tran {
                    count := 1
                    values[0] := 1
                    position.x := 1
                    points[0].x := 1
                    Point { x = 1 }.x := 1
                    inline for (worker in workers) {
                        worker.done := true
                    }
                    for (index in 0..count) {
                        index := 0
                    }
                }
            }
            """);
        parsedPackage.assertNoResourceErrors();
    }

    @Test
    void aWrittenSlotNamesItsArray() {
        var values =
                parsedPackage.classByName("Holder").variableByName("values").eObject();

        assertThat(writeTargetAnalysis.writtenDeclaration(target("values[0]"))).isSameAs(values);
        assertThat(writeTargetAnalysis.declarationOf(target("values[0]"))).isNull();
    }

    @Test
    void aMemberWrittenThroughALoopVariableIsTheMember() {
        var done = parsedPackage.classByName("Worker").variableByName("done").eObject();

        assertThat(writeTargetAnalysis.writtenDeclaration(target("worker.done")))
                .isSameAs(done);
    }

    @Test
    void aWrittenLoopVariableIsTheLoopVariable() {
        assertThat(writeTargetAnalysis.writtenDeclaration(target("index")))
                .isInstanceOfSatisfying(VariableDeclaration.class, variable -> {
                    assertThat(OxstsUtils.isLoopVariable(variable)).isTrue();
                });
    }

    @Test
    void aLiteralNamesNoDeclaration() {
        var literal = ((NavigationSuffixExpression) target("Point { x = 1 }.x")).getPrimary();

        assertThat(writeTargetAnalysis.writtenDeclaration(literal)).isNull();
        assertThat(writeTargetAnalysis.declarationOf(literal)).isNull();
    }

    @Test
    void aFieldWriteIsRootedAtWhatItsFieldsAreReadFrom() {
        var point = parsedPackage
                .classByName("Holder")
                .namedTransition("move")
                .eObject()
                .getParameters()
                .getFirst();

        assertThat(writeTargetAnalysis.fieldWriteRoot(target("count")))
                .isInstanceOf(WriteTargetAnalysis.NoFieldWrite.class);
        assertThat(writeTargetAnalysis.fieldWriteRoot(target("values[0]")))
                .isInstanceOf(WriteTargetAnalysis.NoFieldWrite.class);
        assertThat(writeTargetAnalysis.fieldWriteRoot(target("position.x")))
                .isInstanceOf(WriteTargetAnalysis.ThroughVariable.class);
        assertThat(writeTargetAnalysis.fieldWriteRoot(target("points[0].x")))
                .isInstanceOf(WriteTargetAnalysis.ThroughVariable.class);
        assertThat(writeTargetAnalysis.fieldWriteRoot(target("point.x")))
                .isEqualTo(new WriteTargetAnalysis.ThroughParameter(point));
        assertThat(writeTargetAnalysis.fieldWriteRoot(target("Point { x = 1 }.x")))
                .isInstanceOf(WriteTargetAnalysis.ThroughValue.class);
    }

    private Expression target(String text) {
        return EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), AssignmentOperation.class).stream()
                .map(AssignmentOperation::getReference)
                .filter(reference -> {
                    return text.equals(NodeModelUtils.getTokenText(NodeModelUtils.findActualNodeFor(reference)));
                })
                .findFirst()
                .orElseThrow(() -> {
                    return new AssertionError("No assignment to " + text);
                });
    }
}
