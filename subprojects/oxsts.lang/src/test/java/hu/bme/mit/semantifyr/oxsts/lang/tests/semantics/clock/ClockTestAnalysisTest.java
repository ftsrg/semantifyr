/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics.clock;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.clock.ClockTestAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import java.util.List;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ClockTestAnalysisTest {

    private static final String TIMER = """
            package test
            class Timer {
                var elapsed: clock := 0
                var other: clock := 0
                var flag: bool := false
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ClockTestAnalysis clockTestAnalysis;

    @Test
    void onlyATestInAnAssumeNotNegatedAsLessOrGreaterOrEqualIsClosed() {
        var unclosed = unclosedLines(TIMER + """
                redefine tran {
                    if (elapsed <= 5) {
                        flag := true
                    }
                    assume(elapsed < 5)
                    assume(elapsed != 5)
                    assume(!(elapsed <= 5))
                    assume((elapsed <= 5) ^^ flag)
                    flag := elapsed >= 5
                    assume(elapsed <= 6)
                    assume(elapsed >= 7)
                    assume(elapsed == 8)
                    assume(!(elapsed > 9))
                    assume(elapsed <= 10 && flag)
                }
            }
            """);

        assertThat(unclosed)
                .containsExactly(
                        "if (elapsed <= 5) {",
                        "assume(elapsed < 5)",
                        "assume(elapsed != 5)",
                        "assume(!(elapsed <= 5))",
                        "assume((elapsed <= 5) ^^ flag)",
                        "flag := elapsed >= 5");
    }

    @Test
    void aTestIsClosedByAResetOnEveryPathBeforeIt() {
        var unclosed = unclosedLines(TIMER + """
                redefine tran {
                    choice {
                        elapsed := 0
                    } or {
                        elapsed := 0
                        other := 0
                    }
                    if (elapsed < 1) {
                        flag := true
                    }
                    if (other < 1) {
                        flag := false
                    }
                }
            }
            """);

        assertThat(unclosed).containsExactly("if (other < 1) {");
    }

    @Test
    void aConditionalTestIsClosedOnlyOnceEveryClockItReadsIsReset() {
        var unclosed = unclosedLines(TIMER + """
                redefine tran {
                    elapsed := 0
                    if ((if flag then elapsed else other) < 1) {
                        flag := true
                    }
                    other := 0
                    if ((if flag then other else elapsed) < 1) {
                        flag := false
                    }
                }
            }
            """);

        assertThat(unclosed).containsExactly("if ((if flag then elapsed else other) < 1) {");
    }

    @Test
    void aResetCarriesPastAnIfOnlyWhenBothItsBranchesMakeIt() {
        var unclosed = unclosedLines(TIMER + """
                redefine tran {
                    if (flag) {
                        elapsed := 0
                        other := 0
                    } else {
                        elapsed := 0
                    }
                    if (elapsed < 1) {
                        flag := true
                    }
                    if (other < 1) {
                        flag := false
                    }
                }
            }
            """);

        assertThat(unclosed).containsExactly("if (other < 1) {");
    }

    @Test
    void aResetInALoopBodyDoesNotCarryPastTheLoop() {
        var unclosed = unclosedLines(TIMER + """
                redefine tran {
                    for (index in 0..2) {
                        elapsed := 0
                        if (elapsed < 1) {
                            flag := true
                        }
                    }
                    if (elapsed < 2) {
                        flag := false
                    }
                }
            }
            """);

        assertThat(unclosed).containsExactly("if (elapsed < 2) {");
    }

    private List<String> unclosedLines(String source) {
        var parsedPackage = parseHelper.parse(source);
        parsedPackage.assertNoResourceErrors();
        var lines = source.lines().toList();
        var transition = parsedPackage.classByName("Timer").anonymousMain().eObject();
        return clockTestAnalysis.unclosedTests(transition).stream()
                .map(comparison -> {
                    return lines.get(
                                    NodeModelUtils.findActualNodeFor(comparison).getStartLine() - 1)
                            .trim();
                })
                .toList();
    }
}
