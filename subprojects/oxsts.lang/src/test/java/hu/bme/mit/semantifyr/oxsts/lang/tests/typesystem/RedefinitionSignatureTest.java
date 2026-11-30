/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.typesystem;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class RedefinitionSignatureTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void transitionRedefinitionWithSameSignaturePasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node { }
            abstract class Base {
                abstract tran enter(from: Node)
            }
            class Child : Base {
                redefine tran enter(from: Node) { }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void transitionRedefinitionWithFewerParametersIsFlagged() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node { }
            abstract class Base {
                abstract tran enter(from: Node)
            }
            class Child : Base {
                redefine tran enter() { }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.REDEFINITION_SIGNATURE_MISMATCH, "1 parameter");
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.REDEFINITION_SIGNATURE_MISMATCH, 7);
    }

    @Test
    void propertyRedefinitionWithMoreParametersIsFlagged() {
        var parsedPackage = parseHelper.parse("""
            package test
            abstract class Base {
                abstract prop check(): bool
            }
            class Child : Base {
                redefine prop check(limit: int): bool { return limit > 0 }
            }
            """, CheckMode.ALL);

        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.REDEFINITION_SIGNATURE_MISMATCH, "0 parameters");
    }
}
