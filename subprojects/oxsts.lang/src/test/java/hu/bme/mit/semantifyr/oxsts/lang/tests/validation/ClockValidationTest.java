/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.validation;

import static hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import java.util.ArrayList;
import org.apache.logging.log4j.core.LogEvent;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ClockValidationTest {

    private static final String TIMER = """
            package test
            class Timer {
                var elapsed: clock := 0
                var other: clock := 0
                var flag: bool := false
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void clockIsResetAndComparedWithIntegersByEveryOperator() {
        var parsedPackage =
                parseHelper.parse(testModel(getClass(), "clock_reset_and_compared.semantifyr"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void arithmeticOnAClockIsRejected() {
        assertOnlyClockError("""
                assume(elapsed + 1 <= 5)
            """);
    }

    @Test
    void havocOfAClockIsRejected() {
        assertOnlyClockError("""
                havoc(elapsed)
            """);
    }

    @Test
    void resetToAnythingButZeroIsRejected() {
        assertOnlyClockError("""
                elapsed := 1
            """);
    }

    @Test
    void clockInitializerOtherThanZeroIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                var elapsed: clock := 3
            }
            """, CheckMode.ALL);

        assertOnlyClockError(parsedPackage, 3);
    }

    @Test
    void comparisonOfTwoClocksIsRejected() {
        assertOnlyClockError("""
                assume(elapsed <= other)
            """);
    }

    @Test
    void comparisonWithANonIntegerIsRejected() {
        assertOnlyClockError("""
                assume(elapsed == true)
            """);
    }

    @Test
    void comparisonWithAnOptionalBoundIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                refers limit: int[0..1] = 5
                var elapsed: clock := 0
                redefine tran {
                    assume(elapsed <= limit)
                }
            }
            """, CheckMode.ALL);

        assertOnlyClockError(parsedPackage, 6);
    }

    @Test
    void clockReadOutsideAComparisonIsRejected() {
        assertOnlyClockError("""
                assume(elapsed)
            """);
    }

    @Test
    void clockArgumentIsRejected() {
        assertOnlyClockError("""
                inline observe(elapsed)
            """);
    }

    @Test
    void clockParameterIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                tran restart(timer: clock) {
                }
            }
            """, CheckMode.ALL);

        assertOnlyClockError(parsedPackage, 3);
    }

    @Test
    void clockRecordFieldIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Stamp {
                var elapsed: clock := 0
            }
            """, CheckMode.ALL);

        assertOnlyClockError(parsedPackage, 3);
    }

    @Test
    void clockArrayIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                var elapsed: clock[2] := [0, 0]
            }
            """, CheckMode.ALL);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .anySatisfy(issue -> {
                    assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.INCORRECT_CLOCK_USE);
                    assertThat(issue.getLineNumber()).isEqualTo(3);
                });
    }

    @Test
    void conditionalWithAClockBranchAndAnIntegerBranchIsRejected() {
        var parsedPackage = parseHelper.parse(TIMER + """
                redefine tran {
                    assume((if flag then elapsed else 5) >= 3)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.TYPE_MISMATCH + "@7", OxstsIssueCodes.INCORRECT_CLOCK_USE + "@7");
    }

    @Test
    void clockWhoseMultiplicityDoesNotEvaluateGetsNoClockError() {
        var loggedErrors = new ArrayList<LogEvent>();
        var parsedPackage = ValidatorErrorLog.recording(loggedErrors, () -> {
            return parseHelper.parse("""
                    package test
                    class Timer {
                        var elapsed: clock[missing] := 0
                    }
                    """, CheckMode.ALL);
        });

        assertThat(loggedErrors).isEmpty();
        assertThat(parsedPackage.getIssues()).isNotEmpty().noneSatisfy(issue -> {
            assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.INCORRECT_CLOCK_USE);
        });
    }

    @Test
    void propertyReadingAClockIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                var elapsed: clock := 0
                redefine prop {
                    return AG elapsed <= 5
                }
            }
            """, CheckMode.ALL);

        assertOnlyClockError(parsedPackage, 5);
    }

    @Test
    void propertyReadingAClockForAnAssumptionPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                var elapsed: clock := 0
                prop isUp(): bool {
                    return elapsed >= 5
                }
                redefine tran {
                    assume(isUp())
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void localClockIsRejected() {
        assertOnlyClockError("""
                var lap: clock := 0
            """);
    }

    @Test
    void clockFeatureIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                refers elapsed: clock
            }
            """, CheckMode.ALL);

        assertOnlyClockError(parsedPackage, 3);
    }

    @Test
    void aClockTestOutsideInitThatIsNotClosedIsWarned() {
        var source = TIMER + """
                redefine init {
                    if (elapsed < 1) {
                        flag := true
                    }
                }
                redefine tran {
                    assume(elapsed < 5)
                }
            }
            """;
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .isEmpty();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.CLOCK_TEST_NOT_CLOSED.equals(issue.getCode());
                })
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getSeverity()).isEqualTo(Severity.WARNING);
                    assertThat(issue.getLineNumber()).isEqualTo(12);
                });
    }

    private void assertOnlyClockError(String body) {
        var parsedPackage = parseHelper.parse(TIMER + """
                tran observe(value: int) {
                }
                redefine tran {
            """ + body + """
                }
            }
            """, CheckMode.ALL);

        assertOnlyClockError(parsedPackage, 9);
    }

    private void assertOnlyClockError(WrappedOxstsPackage parsedPackage, int line) {
        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.INCORRECT_CLOCK_USE);
                    assertThat(issue.getLineNumber()).isEqualTo(line);
                });
    }
}
