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
import org.eclipse.xtext.diagnostics.Diagnostic;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class ArgumentListValidationTest {

    private static final String COUNTER = """
            package test
            class Counter {
                var count: int := 0
                tran add(first: int, second: int[0..1], third: int[0..1]) {
                    count := count + first
                }
                redefine tran {
                    %s
                }
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void parameterNamedTwiceIsRejectedAtTheSecondArgument() {
        var source = COUNTER.formatted("inline add(first = 1, first = 2)");

        assertOnlyErrorAt(source, OxstsIssueCodes.PARAMETER_BOUND_TWICE, "first = 2");
    }

    @Test
    void positionalArgumentAfterANamedOneIsRejected() {
        var source = COUNTER.formatted("inline add(second = 1, 2)");

        assertOnlyErrorAt(source, OxstsIssueCodes.POSITIONAL_ARGUMENT_AFTER_NAMED, "2)");
    }

    @Test
    void positionalArgumentAfterANamedOneIsNotTypeChecked() {
        var source = COUNTER.formatted("inline add(third = 3, true)");

        assertOnlyErrorAt(source, OxstsIssueCodes.POSITIONAL_ARGUMENT_AFTER_NAMED, "true)");
    }

    @Test
    void positionalArgumentAfterAnUnresolvedNamedOneIsRejectedNamingTheWrittenParameter() {
        var source = COUNTER.formatted("inline add(fourth = 1, 2)");
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        assertThat(parsedPackage.getResourceErrors()).isNotEmpty();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.POSITIONAL_ARGUMENT_AFTER_NAMED.equals(issue.getCode());
                })
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getSeverity()).isEqualTo(Severity.ERROR);
                    assertThat(issue.getOffset()).isEqualTo(source.indexOf("2)"));
                    assertThat(issue.getMessage()).contains("'fourth'");
                });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "inline add(second = 1, 2, 3, 4)",
                "inline add(fourth = 1, 2, 3, 4)",
            })
    void positionalArgumentsAfterANamedOneGetOnlyTheOrderingError(String statement) {
        var parsedPackage = parseHelper.parse(COUNTER.formatted(statement), CheckMode.ALL);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR
                            && !Diagnostic.LINKING_DIAGNOSTIC.equals(issue.getCode());
                })
                .hasSize(3)
                .allSatisfy(issue -> {
                    assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.POSITIONAL_ARGUMENT_AFTER_NAMED);
                });
    }

    @Test
    void positionalAnnotationArgumentAfterANamedOneIsRejected() {
        var source = """
                package test
                annotation Pair(first: int, second: bool)
                @Pair(first = 1, true)
                class Annotated {
                }
                """;

        assertOnlyErrorAt(source, OxstsIssueCodes.POSITIONAL_ARGUMENT_AFTER_NAMED, "true)");
    }

    @Test
    void annotationWithMoreArgumentsThanParametersIsRejected() {
        var source = """
                package test
                annotation Pair(first: int, second: bool)
                @Pair(1, true, 2)
                class Annotated {
                }
                """;

        assertOnlyErrorAt(source, OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT, "@Pair");
    }

    @Test
    void annotationLeavingARequiredParameterUnboundIsRejected() {
        var source = """
                package test
                annotation Pair(first: int, second: bool, third: int[0..1])
                @Pair(second = true)
                class Annotated {
                }
                """;

        assertOnlyErrorAt(source, OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT, "@Pair");
    }

    private void assertOnlyErrorAt(String source, String code, String argumentText) {
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> issue.getSeverity() == Severity.ERROR)
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getCode()).isEqualTo(code);
                    assertThat(issue.getOffset()).isEqualTo(source.indexOf(argumentText));
                });
    }
}
