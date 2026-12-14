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
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import java.util.List;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ObservedPropertyValidationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void namedPropertiesWithoutParametersAndTheirRedefinitionsMayBeObserved() {
        var parsedPackage = parseHelper.parse("""
            package test
            annotation Role(name: string)
            class Lamp {
                var level: int := 0
                refers partner: Lamp[0..1]
                @Trace
                @Role("lit")
                prop lit(): bool {
                    return level > 0
                }
                @Trace
                prop peer(): Lamp[0..1] {
                    return partner
                }
            }
            class Dimmer : Lamp {
                redefine prop lit(): bool {
                    return level > 2
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void anAnonymousPropertyOrOneWithParametersIsNoObservedProperty() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Lamp {
                var level: int := 0
                @Trace
                prop above(limit: int): bool {
                    return level > limit
                }
                @Trace
                redefine prop {
                    return level >= 0
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(errorsOf(parsedPackage))
                .containsExactly(
                        OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET + "@4",
                        OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET + "@8");
    }

    @Test
    void anObservedPropertyReturnsOneValueThatIsNotARecord() {
        var parsedPackage = parseHelper.parse("""
            package test
            record Point {
                var x: int := 0
            }
            class Lamp {
                var position: Point := Point { x = 0 }
                var levels: int[2] := [0, 0]
                @Trace
                prop where(): Point {
                    return position
                }
                @Trace
                prop all(): int[2] {
                    return levels
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(errorsOf(parsedPackage))
                .containsExactly(
                        OxstsIssueCodes.UNSUPPORTED_FEATURE + "@9", OxstsIssueCodes.UNSUPPORTED_FEATURE + "@13");
    }

    @Test
    void anObservedPropertyAndItsRedefinitionsAreNotTemporal() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Lamp {
                var level: int := 0
                @Trace
                prop lit(): bool {
                    return level > 0
                }
            }
            class Dimmer : Lamp {
                redefine prop lit(): bool {
                    return AG level > 0
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(errorsOf(parsedPackage)).containsExactly(OxstsIssueCodes.MISPLACED_TEMPORAL_OPERATOR + "@11");
    }

    @Test
    void anObservedPropertyReadsNoClock() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Timer {
                var waited: clock := 0
                @Trace
                prop late(): bool {
                    return waited > 5
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(errorsOf(parsedPackage)).containsExactly(OxstsIssueCodes.INCORRECT_CLOCK_USE + "@6");
    }

    private static List<String> errorsOf(WrappedOxstsPackage parsedPackage) {
        return parsedPackage.getIssues().stream()
                .filter(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .map(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .toList();
    }
}
