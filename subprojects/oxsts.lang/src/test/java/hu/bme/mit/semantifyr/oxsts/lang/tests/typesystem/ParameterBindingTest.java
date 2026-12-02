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
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ParameterBindingTest {

    private static final String COUNTER = """
            package test
            class Counter {
                var count: int := 0
                tran addBy(amount: int) {
                    count := count + amount
                }
                redefine tran {
                    inline %s
                }
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void missingRequiredArgument_isRejected() {
        assertOnlyErrorAt(COUNTER.formatted("addBy()"), OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT, "addBy()");
    }

    @Test
    void extraArgument_isRejected() {
        assertOnlyErrorAt(
                COUNTER.formatted("addBy(1, 2)"), OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT, "addBy(1, 2)");
    }

    @Test
    void requiredAfterOptional_isRejected() {
        var source = """
                package test
                class Counter {
                    var count: int := 0
                    tran addBad(delta: int[0..1], amount: int) {
                        count := count + amount
                    }
                }
                """;

        assertOnlyErrorAt(source, OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT, "amount: int");
    }

    @Test
    void annotationDeclarationParameterOrder_isAlsoChecked() {
        var source = """
                package test
                annotation Tagged(maybe: string[0..1], required: string)
                """;

        assertOnlyErrorAt(source, OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT, "required");
    }

    @Test
    void annotationNamedArgumentOfWrongType_isRejected() {
        var source = """
                package test
                annotation Pair(first: int, second: bool)
                @Pair(second = 1, first = 2)
                class Annotated {
                }
                """;

        assertOnlyErrorAt(source, OxstsIssueCodes.TYPE_MISMATCH, "second = 1");
    }

    private void assertOnlyErrorAt(String source, String code, String elementText) {
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getCode()).isEqualTo(code);
                    assertThat(issue.getOffset()).isEqualTo(source.indexOf(elementText));
                });
    }
}
