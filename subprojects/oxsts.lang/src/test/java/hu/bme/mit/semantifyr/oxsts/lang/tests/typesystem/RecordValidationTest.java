/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.typesystem;

import static hu.bme.mit.semantifyr.oxsts.lang.tests.IssueAssertions.assertErrorAt;
import static hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.linking.impl.XtextLinkingDiagnostic;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.Issue;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class RecordValidationTest {

    private static final String RECORDS = """
            package test
            enum Color {
                Red,
                Green,
            }
            record Point {
                var x: int := 0
                var y: int := 0
            }
            record Segment {
                var from: Point := Point { x = 0 }
                var to: Point := Point { x = 0 }
                var color: Color := Color::Red
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void recordFieldsAreReadWrittenComparedAndHavoced() {
        var parsedPackage =
                parseHelper.parse(RECORDS + testModel(getClass(), "record_fields.semantifyr"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void writingAFieldOfARecordParameterIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                tran reset(target: Point) {
                    target.x := 0
                    havoc(target.y)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertOnlyErrorsAt(parsedPackage, OxstsIssueCodes.INCORRECT_ASSIGNMENT, 17, 18);
    }

    @Test
    void recursiveRecordIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Node {
                var value: int := 0
                var next: Node
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrorAt(parsedPackage, OxstsIssueCodes.RECURSIVE_RECORD, 2);
    }

    @Test
    void mutuallyRecursiveRecordsAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Left {
                var right: Right
            }
            record Right {
                var left: Left
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.RECURSIVE_RECORD.equals(issue.getCode());
                })
                .hasSize(2);
    }

    @Test
    void orderingComparisonOfRecordsIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 0 }
                var previous: Point := Point { x = 0 }
                redefine prop {
                    return EF position < previous
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 19);
    }

    @Test
    void recordComparedWithNothingIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 0 }
                redefine prop {
                    return EF position != nothing
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 18);
    }

    @Test
    void classLevelRecordInitializedFromVariableIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 0 }
                var previous: Point := position
            }
            """, CheckMode.ALL);

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH);
    }

    @Test
    void recordConstructedByCallIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 0 }
                redefine tran {
                    position := Point(1, 2)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_CALLED_ELEMENT, 18);
    }

    @Test
    void optionalRecordIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point[0..1] := Point { x = 0 }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 16);
    }

    @Test
    void arrayFieldInRecordIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Samples {
                var values: int[3] := [0, 0, 0]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 3);
    }

    @Test
    void classTypedRecordFieldIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker {
            }
            record Assignment {
                var worker: Worker
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrorAt(parsedPackage, OxstsIssueCodes.UNSUPPORTED_FEATURE, 5);
    }

    @Test
    void recordTypedFeatureIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                refers origin: Point
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 16);
    }

    @Test
    void globalRecordTypedFeatureIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            global reference origin: Point
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 15);
    }

    @Test
    void localArrayOfRecordsIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                redefine tran {
                    var points: Point[2] := [Point { x = 0 }, Point { x = 1 }]
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 17);
    }

    @Test
    void recordLiteralsAreAcceptedWhereRecordValuesAre() {
        var parsedPackage =
                parseHelper.parse(RECORDS + testModel(getClass(), "record_literals.semantifyr"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void fieldAssignedTwiceIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 1, x = 2 }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.DUPLICATE_NAME_ISSUE, 16);
    }

    @Test
    void fieldOfAnotherRecordDoesNotResolve() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 1, color = Color::Red }
            }
            """, CheckMode.ALL);

        assertThat(parsedPackage.getResourceErrors())
                .singleElement()
                .satisfies(error -> assertThat(error.getMessage()).contains("'color'"));
    }

    @Test
    void literalOfAClassDoesNotResolve() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Worker {
                var x: int := 0
            }
            class Holder {
                var position: Point := Worker { x = 1 }
            }
            """, CheckMode.ALL);

        assertThat(parsedPackage.getResourceErrors())
                .allSatisfy(error -> {
                    assertThat(error).isInstanceOf(XtextLinkingDiagnostic.class);
                })
                .anySatisfy(error -> {
                    assertThat(error.getMessage()).contains("'Worker'");
                });
    }

    @Test
    void fieldValueOfAnotherTypeIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = true }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 16);
    }

    @Test
    void literalOfAnotherRecordIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 0 }
                redefine tran {
                    position := Segment { from = position, to = position }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 18);
    }

    @Test
    void classLevelLiteralOfRuntimeValuesIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var offset: int := 0
                var position: Point := Point { x = offset }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH, 17);
    }

    @Test
    void literalIsNoWriteTarget() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                redefine tran {
                    Point { x = 1 }.x := 2
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_ASSIGNMENT, 17);
    }

    @Test
    void literalEvaluatedAtCompileTimeIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                refers same: bool = Point { x = 1 } == Point { x = 1 }
                redefine tran {
                    inline if (Point { x = 1 } != Point { x = 2 }) {
                    }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertOnlyErrorsAt(parsedPackage, OxstsIssueCodes.UNSUPPORTED_FEATURE, 16, 16, 18, 18);
    }

    @Test
    void recordWithTwoFieldsOfOneNameIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Pair {
                var first: int := 0
                var first: int := 1
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrorAt(parsedPackage, OxstsIssueCodes.DUPLICATE_NAME_ISSUE, 4);
    }

    @Test
    void orderingComparisonWithLiteralIsRejected() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 0 }
                redefine prop {
                    return EF position < Point { x = 1 }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 18);
    }

    @Test
    void recordNameIsNoValue() {
        var parsedPackage = parseHelper.parse(RECORDS + """
            class Holder {
                var position: Point := Point { x = 0 }
                redefine tran {
                    position := Point {}
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 18);
    }

    private static void assertOnlyErrorsAt(WrappedOxstsPackage parsedPackage, String code, Integer... lines) {
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .allSatisfy(issue -> {
                    assertThat(issue.getCode()).isEqualTo(code);
                })
                .extracting(Issue::getLineNumber)
                .containsExactlyInAnyOrder(lines);
    }
}
