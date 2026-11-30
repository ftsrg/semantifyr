/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.typesystem;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.resource.XtextSyntaxDiagnostic;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.Issue;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ArraySizeFromBindingTest {

    private static final String STORE = """
            package test
            record Message {
                var kind: int := 0
                var urgent: bool := false
            }
            class Item
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void sizeFromABindingIsAnArrayIndexedAssignedAndComparedWithoutError() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int
                var slots: int[capacity] := [0, ...]
                var backup: int[capacity] := [1, 2, ...]
                var index: int := 0
                var same: bool := false

                tran put(value: int) {
                    slots[capacity - 1] := value
                    slots[index] := slots[0]
                    backup := slots
                    same := slots == backup
                    havoc(slots)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void sizeWithoutALowerBoundOfNoneAdmitsNoNothing() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Port {
                refers capacity: int
                var items: Item[capacity] := [nothing, ...]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 9);
    }

    @Test
    void singleValueWhereAnArrayOfASizeFromABindingStandsIsRejected() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int
                var slots: int[capacity] := 0
                var value: int := 0
                var same: bool := false

                tran read() {
                    value := slots
                    slots := value
                    slots := 7
                    same := slots == 0
                    same := 7 == slots
                }
            }
            """, CheckMode.ALL);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .hasSize(6)
                .allSatisfy(issue -> {
                    assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.TYPE_MISMATCH);
                });
    }

    @Test
    void literalOfOneValueAgainstASizeFromABindingIsAnArrayWhoseLengthTheCompilerChecks() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int
                var slots: int[capacity] := [7]
                var same: bool := false

                tran reset() {
                    slots := [7]
                    same := slots == [7]
                    same := [7] != slots
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void literalEndingInRepeatOutsideAnInitialValueIsRejected() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int
                var slots: int[capacity] := [0, ...]
                var value: int := [0, ...]
                var same: bool := false

                tran reset() {
                    slots := [0, ...]
                    same := slots == [0, ...]
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .allSatisfy(issue -> {
                    assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.TYPE_MISMATCH);
                })
                .extracting(Issue::getLineNumber)
                .containsOnly(10, 14, 15);
    }

    @Test
    void literalEndingInRepeatTakesItsLengthFromALiteralSize() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                var filled: int[3] := [1, 2, 3, ...]
                var padded: int[3] := [1, ...]

                redefine tran {
                    var local: int[2] := [0, ...]
                    filled[0] := local[1]
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void prefixLongerThanALiteralSizeIsRejected() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                var slots: int[2] := [1, 2, 3, ...]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 8);
    }

    @Test
    void repeatWithoutAValueIsAParseError() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                var slots: int[2] := [...]
            }
            """);

        assertThat(parsedPackage.getResourceErrors()).singleElement().isInstanceOf(XtextSyntaxDiagnostic.class);
    }

    @Test
    void localArraySizedFromABindingIsRejected() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int

                redefine tran {
                    var local: int[capacity] := [0, ...]
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 11);
    }

    @Test
    void localArraySizedByAnUnresolvedNameGetsNoSizeError() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                redefine tran {
                    var local: int[missing] := [0]
                }
            }
            """, CheckMode.ALL);

        assertThat(parsedPackage.getIssues()).isNotEmpty().noneSatisfy(issue -> {
            assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.UNSUPPORTED_FEATURE);
        });
    }

    @Test
    void parameterSizedFromABindingIsAnArrayParameter() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int

                tran put(values: int[capacity]) {
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 10);
    }

    @Test
    void sizeReadingAVariableIsRejected() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                var count: int := 2
                var slots: int[count] := [0, ...]
            }
            """, CheckMode.ALL);

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH);
    }

    @Test
    void arrayOfRecordsInAClassVariableIsReadWrittenAndCopiedAtAnIndex() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int
                var messages: Message[capacity] := [Message { kind = 0 }, ...]
                var fixed: Message[2] := [Message { kind = 1 }, Message { kind = 2 }]
                var value: Message := Message { kind = 3 }
                var index: int := 0

                tran put() {
                    messages[index].kind := 3
                    messages[index] := value
                    value := messages[0]
                    messages[index] := messages[index + 1]
                    fixed[1].urgent := messages[0].urgent
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void arrayOfRecordsAdmittingNothingIsRejected() {
        var parsedPackage = parseHelper.parse(STORE + """
            class Store {
                refers capacity: int
                var messages: Message[0..capacity] := [Message { kind = 0 }, ...]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 9);
    }
}
