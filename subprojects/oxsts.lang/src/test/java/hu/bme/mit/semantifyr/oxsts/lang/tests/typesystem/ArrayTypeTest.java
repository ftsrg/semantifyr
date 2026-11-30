/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.typesystem;

import static hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ArrayTypeTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void indexingWithIntConstantPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var values: int[3] := [0, 0, 0]
                redefine tran {
                    values[0] := 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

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
    void wholeArrayOperationsPass() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var values: int[2] := [0, 0]
                var backup: int[2] := [0, 0]
                var same: bool := false
                redefine tran {
                    backup := values
                    values := [1, 2]
                    havoc(values)
                    same := values == backup || values != [3, 4]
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
                redefine prop { return AG pair == triple }
            }
            """, CheckMode.ALL);

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "array of the same size");
    }

    @Test
    void comparingAnArrayWithAScalarIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var pair: int[2] := [0, 0]
                redefine prop { return AG pair != 1 }
            }
            """, CheckMode.ALL);

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "array of the same size");
    }

    @Test
    void orderingArraysIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var pair: int[2] := [0, 0]
                var other: int[2] := [0, 0]
                redefine prop { return AG pair < other }
            }
            """, CheckMode.ALL);

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "array of the same size");
    }

    @Test
    void slotOfAnArrayAdmittingNothingTakesNothingAndAnOptionalValue() {
        var parsedPackage =
                parseHelper.parse(testModel(getClass(), "slot_admitting_nothing.semantifyr"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void slotOfAnArrayNotAdmittingNothingRefusesNothing() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item
            class Port {
                refers capacity: int
                contains first: Item
                var fixedItems: Item[2] := [first, first]
                var items: Item[capacity] := [first, ...]
                redefine tran {
                    var current: Item[0..1] := first
                    fixedItems[0] := nothing
                    items[0] := current
                }
            }
            """, CheckMode.ALL);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .hasSize(2)
                .allSatisfy(issue -> {
                    assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.TYPE_MISMATCH);
                });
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

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "numeric");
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

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "common type");
    }

    @Test
    void variableWithUnboundedArrayIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var buffer: int[*] := [0]
            }
            """, CheckMode.ALL);

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "compile-time upper bound");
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
        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "unbounded multiplicity `[]`");
    }

    @Test
    void classAndFeatureTypedArraysPass() {
        var parsedPackage =
                parseHelper.parse(testModel(getClass(), "class_and_feature_typed_arrays.semantifyr"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void readThroughAnArraySlotPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker {
                var done: bool := false
            }
            class Team {
                contains first: Worker
                var queue: Worker[2] := [first, first]
                redefine prop {
                    return EF queue[0].done
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void localClassTypedArrayIsAccepted() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker { }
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
    void optionalClassTypedVariableIsNotAnArray() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker { }
            class Team {
                contains worker: Worker
                var current: Worker[0..1] := nothing
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void enumTypedArrayPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            enum Color { Red, Green }
            class Buffer {
                var colors: Color[2] := [Color::Red, Color::Green]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void indexedExpressionTypeIsTheElementType() {
        // Assignment of `values[0]` (int element) to an int variable works.
        // If we didn't reduce the array's multiplicity to ONE on indexing,
        // this would flag a multiplicity mismatch.
        var parsedPackage = parseHelper.parse("""
            package test
            class Buffer {
                var values: int[3] := [1, 2, 3]
                var first: int := 0
                redefine tran {
                    first := values[0]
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

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.TYPE_MISMATCH, "non-array");
    }
}
