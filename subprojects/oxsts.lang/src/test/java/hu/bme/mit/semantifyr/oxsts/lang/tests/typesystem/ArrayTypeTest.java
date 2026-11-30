/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.typesystem;

import static hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.Issue;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ArrayTypeTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void indexingWithIntVariablePasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var values: int[3] := [0, 0, 0]
                var index: int := 0
                redefine tran {
                    values[index] := 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void comparingArraysOfDifferentSizesIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var pair: int[2] := [0, 0]
                var triple: int[3] := [0, 0, 0]
                redefine prop {
                    return AG pair == triple
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void slotOfAnArrayAdmittingNothingTakesNothingAndAnOptionalValue() {
        var parsedPackage =
                parseHelper.parse(testModel(getClass(), "slot_admitting_nothing.semantifyr"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void indexingWithBoolIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var values: int[3] := [0, 0, 0]
                var flag: bool := false
                redefine tran {
                    values[flag] := 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void arrayLiteralWithHomogeneousElementsPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var values: int[3] := [1, 2, 3]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void arrayLiteralWithMixedTypesIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var values: int[2] := [1, true]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 3);
    }

    @Test
    void variableWithUnboundedArrayIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var buffer: int[*] := [0]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 3);
    }

    @Test
    void variableWithAnArrayOfNoSizeIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var buffer: int[] := [0]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 3);
    }

    @Test
    void localClassTypedArrayIsAccepted() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker {
            }
            class Team {
                contains worker: Worker
                redefine tran {
                    var slots: Worker[2] := [worker, worker]
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void indexingIntoScalarIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var scalar: int := 0
                redefine tran {
                    scalar[0] := 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    // the compiler indexes only a variable's slots, so an array literal has none to select
    @Test
    void indexingAnArrayLiteralIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Indexing {
                var counter: int := 0
                redefine tran {
                    counter := [1, 2, 3][1]
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.UNSUPPORTED_FEATURE, 5);
    }

    @Test
    void nothingIsNoValueOfAWholeArray() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                refers capacity: int = 3
                var items: int[0..3] := [0, 0, 0]
                var sized: int[0..capacity] := [0, 0, 0]
                redefine tran {
                    items := nothing
                    sized := nothing
                    items[0] := nothing
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> issue.getSeverity() == Severity.ERROR)
                .extracting(Issue::getCode, Issue::getLineNumber)
                .containsExactly(
                        tuple(OxstsIssueCodes.TYPE_MISMATCH, 7),
                        tuple(OxstsIssueCodes.TYPE_MISMATCH, 8));
    }
}
