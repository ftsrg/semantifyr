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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class DivisionByZeroValidationTest {

    private static final String RATIO = """
            package test
            class Ratio {
                var divisor: int := 0
                var result: real := 0.0

                redefine tran {
                    result := %s
                }
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @ParameterizedTest
    @ValueSource(
            strings = {
                "10 / 0",
                "10.0 / 0.0",
            })
    void aDivisorThatIsZeroAsAConstantIsRejected(String expression) {
        var source = RATIO.formatted(expression);

        assertThat(divisionIssues(source)).singleElement().satisfies(issue -> {
            assertThat(issue.getSeverity()).isEqualTo(Severity.ERROR);
            assertThat(issue.getOffset()).isEqualTo(source.indexOf(expression) + expression.lastIndexOf(' ') + 1);
        });
    }

    @Test
    void aDivisorThatReadsTheStateIsAccepted() {
        assertThat(divisionIssues(RATIO.formatted("10 / divisor"))).isEmpty();
    }

    private List<Issue> divisionIssues(String source) {
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.getIssues().stream()
                .filter(it -> {
                    return OxstsIssueCodes.DIVISION_BY_ZERO.equals(it.getCode());
                })
                .toList();
    }
}
