/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.eclipse.xtext.util.CancelIndicator;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.IResourceValidator;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class VariableInitializerValidationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ParseHelper<InlinedOxsts> inlinedParseHelper;

    @Inject
    private IResourceValidator resourceValidator;

    @Test
    void classVariableWithoutInitializerIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Counter {
                var count: int
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MISSING_INITIALIZER, 3);
    }

    @Test
    void localVariableWithoutInitializerIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Counter {
                var count: int := 0
                redefine tran {
                    var next: int
                    count := next
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MISSING_INITIALIZER, 5);
    }

    @Test
    void recordFieldWithoutInitializerIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Point {
                var x: int
                var y: int := 0
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MISSING_INITIALIZER, 3);
    }

    @Test
    void recordVariableWhoseFieldsAllHaveDefaultsStillNeedsAnInitializer() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Point {
                var x: int := 0
                var y: int := 0
            }
            class Holder {
                var position: Point
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MISSING_INITIALIZER, 7);
    }

    @Test
    void classTypedVariableWithoutInitializerIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker {
            }
            class Pool {
                contains first: Worker
                var picked: Worker
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MISSING_INITIALIZER, 6);
    }

    @Test
    void clockWithoutInitializerIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                var elapsed: clock
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MISSING_INITIALIZER, 3);
    }

    @Test
    void arrayLiteralShorterThanARangedArrayIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var slots: int[1..3] := [1, 2]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MISSING_INITIALIZER, 3);
    }

    @Test
    void loopVariablesAndParametersNeedNoInitializer() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Counter {
                var count: int := 0
                tran add(amount: int) {
                    count := count + amount
                }
                redefine tran {
                    inline for (step in 0..2) {
                        inline add(step)
                    }
                    for (index in 0..2) {
                        count := count + index
                    }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void inlinedModelVariableWithoutInitializerIsRejected() throws Exception {
        var inlinedOxsts = inlinedParseHelper.parse("""
            inlined oxsts of semantifyr::Anything
            var count: int
            init {
            }
            tran {
            }
            prop {
                AG true
            }
            """);

        var issues = resourceValidator.validate(inlinedOxsts.eResource(), CheckMode.ALL, CancelIndicator.NullImpl);

        assertThat(issues).singleElement().satisfies(issue -> {
            assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.MISSING_INITIALIZER);
            assertThat(issue.getLineNumber()).isEqualTo(2);
        });
    }
}
