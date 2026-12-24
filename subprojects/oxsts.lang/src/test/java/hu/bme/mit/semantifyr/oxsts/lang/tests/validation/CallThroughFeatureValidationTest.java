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
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@InjectWithOxsts
public class CallThroughFeatureValidationTest {

    private static final String WORKERS = testModel(CallThroughFeatureValidationTest.class, "workers.semantifyr");

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void inlineCallThroughAManyValuedFeatureIsRejected() {
        var model = """
            class Host {
                contains team: Team
                redefine tran {
                    inline team.workers.step()
                }
            }
            """;

        assertOnlyErrorAt(WORKERS + model, "team.workers.step");
    }

    @Test
    void propertyCallThroughAManyValuedFeatureIsRejected() {
        var model = """
            class Lead : Team {
                redefine prop {
                    return EF workers.isDone()
                }
            }
            """;

        assertOnlyErrorAt(WORKERS + model, "workers.isDone");
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "none",
            value = {
                "Worker       | held.step()  | none",
                "Worker       | held?.step() | OXSTS.INCORRECT_CALL_HOLDER_MULTIPLICITY",
                "Worker[0..1] | held.step()  | OXSTS.INCORRECT_CALL_HOLDER_MULTIPLICITY",
                "Worker[0..1] | held?.step() | none",
            })
    void inlineCallOperatorFollowsTheHolderMultiplicity(String type, String call, String expectedCode) {
        var source = WORKERS + """
            class Host {
                contains held: %s
                tran act() {
                    inline %s
                }
            }
            """.formatted(type, call);
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        var errors = parsedPackage.getIssues().stream()
                .filter(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .toList();
        if (expectedCode == null) {
            assertThat(errors).isEmpty();
        } else {
            assertThat(errors).singleElement().satisfies(issue -> {
                assertThat(issue.getCode()).isEqualTo(expectedCode);
                assertThat(issue.getOffset()).isEqualTo(source.indexOf(call));
            });
        }
    }

    @Test
    void propertyCallThroughAnOptionalFeatureWithADotPasses() {
        var parsedPackage = parseHelper.parse(WORKERS + """
            class Lead : Team {
                redefine prop {
                    return EF spare.isDone()
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    private void assertOnlyErrorAt(String source, String navigationText) {
        var parsedPackage = parseHelper.parse(source, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.CALL_THROUGH_MANY_VALUED_FEATURE);
                    assertThat(issue.getOffset()).isEqualTo(source.indexOf(navigationText));
                });
    }
}
