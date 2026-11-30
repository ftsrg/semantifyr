/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.validation;

import static hu.bme.mit.semantifyr.oxsts.lang.tests.IssueAssertions.assertErrorAt;
import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import java.util.ArrayList;
import org.apache.logging.log4j.core.LogEvent;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// A transition has no value, so the inliner runs it only as an inline call.
@InjectWithOxsts
public class TransitionCallValidationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void inlineCallsOfTransitionsPass() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker {
                var done: bool := false
                tran step() {
                    done := true
                }
            }
            class Host {
                contains worker: Worker
                contains spare: Worker[0..1]
                tran step() {
                }
                redefine tran {
                    inline step()
                    inline worker.step()
                    inline spare?.step()
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "flag := worker.step()",
                "assume(worker.step())",
                "inline remember(worker.step())",
            })
    void aTransitionCalledOutsideAnInlineCallIsRejected(String statement) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker {
                tran step() {
                }
            }
            class Host {
                contains worker: Worker
                var flag: bool := false
                tran remember(value: bool) {
                    flag := value
                }
                redefine tran {
                    %s
                }
            }
            """.formatted(statement), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrorAt(parsedPackage, OxstsIssueCodes.INCORRECT_CALLED_ELEMENT, 13);
    }

    @Test
    void aTransitionNamedWithoutACallFailsNoCheck() {
        var loggedErrors = new ArrayList<LogEvent>();
        var parsedPackage = ValidatorErrorLog.recording(loggedErrors, () -> {
            return parseHelper.parse("""
                    package test
                    class Worker {
                        tran step() {
                        }
                    }
                    class Host {
                        contains worker: Worker
                        var flag: bool := false
                        redefine tran {
                            flag := worker.step
                        }
                    }
                    """, CheckMode.ALL);
        });

        parsedPackage.assertNoResourceErrors();
        assertThat(loggedErrors).isEmpty();
    }
}
