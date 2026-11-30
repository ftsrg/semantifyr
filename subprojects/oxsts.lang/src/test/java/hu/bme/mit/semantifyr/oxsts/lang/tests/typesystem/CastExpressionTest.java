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
public class CastExpressionTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void castIntToAnyIsRejectedAsWidening() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    var result: any := 0
                    result := value as any
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INVALID_CAST, 6);
    }

    @Test
    void castAnyToIntIsAcceptedAsNarrowingCast() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var anyValue: any := 0
                redefine tran {
                    var intValue: int := 0
                    intValue := anyValue as int
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void castBaseToChildIsAccepted() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Base { }
            class Child : Base { }
            class Host {
                contains bases: Base[0..*]
                contains child: Child[1] subsets bases
                var selected: bases[0..1] := nothing
                redefine tran {
                    var narrowed: Child[0..1] := nothing
                    narrowed := selected as Child
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void narrowingCastInsideAPropertyIsAccepted() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Base { }
            class Child : Base { }
            class Host {
                contains items: Base[0..*]
                contains child: Child[1] subsets items
                var selected: items[0..1] := nothing
                redefine prop { return AG (selected == nothing || (selected as Child) == child) }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void wideningCastInsideAPropertyIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Base {
            }
            class Child : Base {
            }
            class Host {
                contains child: Child[1]
                redefine prop {
                    return AG (child as Base) == child
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INVALID_CAST, 9);
    }
}
