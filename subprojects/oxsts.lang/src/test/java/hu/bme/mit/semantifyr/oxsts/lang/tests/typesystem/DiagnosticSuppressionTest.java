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
import org.eclipse.xtext.diagnostics.Diagnostic;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class DiagnosticSuppressionTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void arithmeticErrorDoesNotCascadeToAssignment() {
        var source = """
            package test
            class Holder {
                var counter: int := 0
                var flag: bool := false
                redefine tran {
                    counter := flag + 1
                }
            }
            """;
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        var typeMismatches = parsedPackage.getIssues().stream()
                .filter(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .filter(issue -> {
                    return OxstsIssueCodes.TYPE_MISMATCH.equals(issue.getCode());
                })
                .toList();
        assertThat(typeMismatches)
                .as("exactly one type-mismatch error should be reported for the inner arithmetic operand, "
                        + "not a cascade to the enclosing assignment")
                .hasSize(1);
        assertThat(typeMismatches.getFirst().getOffset()).isEqualTo(source.indexOf("flag + 1"));
    }

    @Test
    void booleanErrorDoesNotCascadeToAG() {
        var source = """
            package test
            @VerificationCase
            class Holder {
                var flag: bool := true
                var counter: int := 0
                redefine tran { counter := counter + 1 }
                redefine prop { return AG (flag && counter) }
            }
            """;
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        var typeMismatches = parsedPackage.getIssues().stream()
                .filter(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .filter(issue -> {
                    return OxstsIssueCodes.TYPE_MISMATCH.equals(issue.getCode());
                })
                .toList();
        assertThat(typeMismatches)
                .as("only the innermost bool-operand error should fire")
                .hasSize(1);
        assertThat(typeMismatches.getFirst().getOffset()).isEqualTo(source.indexOf("&& counter") + "&& ".length());
    }

    @Test
    void ifGuardErrorDoesNotCascadeToBranches() {
        var source = """
            package test
            class Holder {
                var counter: int := 0
                var result: int := 0
                redefine tran {
                    result := if counter then 1 else 2
                }
            }
            """;
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        var typeMismatches = parsedPackage.getIssues().stream()
                .filter(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .filter(issue -> {
                    return OxstsIssueCodes.TYPE_MISMATCH.equals(issue.getCode());
                })
                .toList();
        assertThat(typeMismatches)
                .as("only the guard type error should fire, not the branch compatibility check")
                .hasSize(1);
        assertThat(typeMismatches.getFirst().getOffset()).isEqualTo(source.indexOf("counter then"));
    }

    @Test
    void comparisonErrorDoesNotCascadeToBooleanOperator() {
        var source = """
            package test
            class Holder {
                var flag: bool := false
                var counter: int := 0
                var result: bool := false
                redefine tran {
                    result := flag && (counter < true)
                }
            }
            """;
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        var typeMismatches = parsedPackage.getIssues().stream()
                .filter(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .filter(issue -> {
                    return OxstsIssueCodes.TYPE_MISMATCH.equals(issue.getCode());
                })
                .toList();
        assertThat(typeMismatches)
                .as("only the innermost comparison error should fire")
                .hasSize(1);
        assertThat(typeMismatches.getFirst().getOffset()).isEqualTo(source.indexOf("counter < true"));
    }

    @Test
    void unresolvedTypeIsTheOnlyError() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var reading: Missing := 0
                var counter: int := 0
                redefine tran {
                    counter := reading
                    assume(reading)
                    assume(reading == 1)
                }
            }
            """, CheckMode.ALL);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> issue.getSeverity() == Severity.ERROR)
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getCode()).isEqualTo(Diagnostic.LINKING_DIAGNOSTIC);
                    assertThat(issue.getMessage()).contains("'Missing'");
                });
    }
}
