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
import java.util.List;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.Issue;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class MixedBooleanOperatorsValidationTest {

    private static final String GUARDS = """
            package test
            class Guards {
                var left: bool := false
                var middle: bool := false
                var right: bool := false
                redefine tran {
                    assume(%s)
                }
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @ParameterizedTest
    @CsvSource({
        "left || middle && right, ||",
        "left && middle || right, ||",
        "left ^^ middle && right, ^^",
        "left || middle ^^ right, ||",
        "(left) || (middle) && right, ||",
    })
    void mixingWithoutParenthesesWarnsAtTheLooserOperator(String expression, String looserOperator) {
        var source = GUARDS.formatted(expression);

        assertThat(mixedOperatorIssues(source)).singleElement().satisfies(issue -> {
            assertThat(issue.getSeverity()).isEqualTo(Severity.WARNING);
            assertThat(issue.getOffset()).isEqualTo(source.indexOf(expression) + expression.indexOf(looserOperator));
        });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "left || (middle && right)",
                "(left || middle) && right",
                "(left && middle) || right",
                "left ^^ (middle && right)",
                "left || (middle ^^ right)",
                "left && middle && right",
                "left || middle || right",
                "(left || middle) && (middle ^^ right)",
            })
    void parenthesesOrASingleOperatorDoNotWarn(String expression) {
        assertThat(mixedOperatorIssues(GUARDS.formatted(expression))).isEmpty();
    }

    private List<Issue> mixedOperatorIssues(String source) {
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.getIssues().stream()
                .filter(it -> {
                    return OxstsIssueCodes.MIXED_BOOLEAN_OPERATORS.equals(it.getCode());
                })
                .toList();
    }
}
