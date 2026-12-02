/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests;

import static org.assertj.core.api.Assertions.assertThat;

import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import org.eclipse.xtext.diagnostics.Severity;

public final class IssueAssertions {

    private IssueAssertions() {}

    public static void assertIssueAt(WrappedOxstsPackage parsedPackage, Severity severity, String code, int line) {
        assertThat(parsedPackage.getIssues()).anySatisfy(issue -> {
            assertThat(issue.getSeverity()).isEqualTo(severity);
            assertThat(issue.getCode()).isEqualTo(code);
            assertThat(issue.getLineNumber()).isEqualTo(line);
        });
    }

    public static void assertErrorAt(WrappedOxstsPackage parsedPackage, String code, int line) {
        assertIssueAt(parsedPackage, Severity.ERROR, code, line);
    }
}
