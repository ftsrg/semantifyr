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
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class AnnotationTargetValidationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void builtinAnnotationsOffTheirTargetsAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item {
            }
            @Control
            class Holder {
                @Shared
                refers other: Item[0..1]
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
                        OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET + "@4",
                        OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET + "@6");
    }

    @Test
    void aUserAnnotationWithATargetIsCheckedLikeAStandardOne() {
        var parsedPackage = parseHelper.parse("""
            package test
            @Target(DeclarationKind::Transition)
            annotation Step
            @Step
            class Holder {
                @Step
                tran step() {
                }
                @Target(DeclarationKind::Class)
                var count: int := 0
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
                        OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET + "@4",
                        OxstsIssueCodes.INCORRECT_ANNOTATION_TARGET + "@9");
    }

    @Test
    void userAnnotationsWithoutATargetMayGoAnywhere() {
        var parsedPackage = parseHelper.parse("""
            package test
            annotation Note
            @Note
            class Holder {
                @Note
                var count: int := 0
                @Note
                tran step() {
                    count := count + 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }
}
