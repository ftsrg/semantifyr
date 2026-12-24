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
public class OrderingComparisonTest {

    private static final String HOLDER = """
            package test
            enum Color {
                Red,
                Green,
            }
            class Holder {
                var count: int := 0
                redefine prop {
                    return AG %s
                }
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void orderingOnNumbersPasses() {
        var parsedPackage = parseHelper.parse(HOLDER.formatted("count <= 3"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void orderingOnEnumsIsRejected() {
        var parsedPackage = parseHelper.parse(HOLDER.formatted("Color::Red < Color::Green"), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 9);
    }
}
