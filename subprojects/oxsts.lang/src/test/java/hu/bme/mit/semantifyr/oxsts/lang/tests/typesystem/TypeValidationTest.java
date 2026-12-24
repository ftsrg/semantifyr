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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class TypeValidationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void assigningIntToIntPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    value := 5
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void assigningBoolToIntIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    value := true
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @Test
    void ifGuardInt_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    if (value) {
                        value := 1
                    } else {
                        value := 0
                    }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @Test
    void ifGuardBool_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var flag: bool := false
                var value: int := 0
                redefine tran {
                    if (flag) {
                        value := 1
                    } else {
                        value := 0
                    }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void assumeWithIntExpression_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    assume(value)
                    value := 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @Test
    void addingBoolsIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                var flag: bool := false
                redefine tran {
                    value := flag + 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void andIngIntsIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                var flag: bool := false
                redefine tran {
                    flag := value && 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void negatingIntIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                var flag: bool := false
                redefine tran {
                    flag := !value
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void comparingIncompatibleTypesIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var flag: bool := false
                var number: int := 0
                var result: bool := false
                redefine tran {
                    result := (flag == number)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 7);
    }

    @Test
    void comparingAnIntWithAStringIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var number: int := 0
                var result: bool := false
                redefine tran {
                    result := number == "hi"
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void assigningSubclassInstanceToBaseFieldPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Base {
            }
            class Child : Base {
            }
            class Host {
                redefine contains children: Child[0..*]
                contains child: Child[1] subsets children
                var selected: children[0..1] := nothing
                redefine tran {
                    selected := child
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void ifThenElseNonBooleanGuard_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var number: int := 0
                redefine tran {
                    var result: int := 0
                    result := if number then 1 else 0
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void ifThenElseIncompatibleBranches_areRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var flag: bool := false
                redefine tran {
                    var result: int := 0
                    result := if flag then 1 else true
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void ifThenElseCompatibleBranchesOfSameType_pass() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var flag: bool := false
                redefine tran {
                    var result: int := 0
                    result := if flag then 1 else 2
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void callArgumentMatchingParameterType_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var total: int := 0
                tran addBy(amount: int) {
                    total := total + amount
                }
                redefine tran {
                    inline addBy(5)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void callArgumentOfWrongType_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var total: int := 0
                tran addBy(amount: int) {
                    total := total + amount
                }
                redefine tran {
                    inline addBy(true)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 8);
    }

    @Test
    void annotationArgumentOfWrongType_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            annotation Tag(priority: int)
            @Tag(true)
            class Holder {
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 3);
    }

    @Test
    void annotationArgumentMatchingParameter_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            annotation Tag(priority: int)
            @Tag(42)
            class Holder {
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void propertyReturningWrongType_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var number: int := 0
                redefine tran {
                    number := 1
                }
                prop signed(): int {
                    return true
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 8);
    }

    @Test
    void propertyReturningDeclaredType_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var number: int := 0
                redefine tran {
                    number := 1
                }
                prop signed(): int {
                    return number + 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void propertyDefaultBoolReturn_enforcesBool() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var number: int := 0
                redefine tran {
                    number := 1
                }
                redefine prop {
                    return number
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 8);
    }

    @Test
    void variableInitializerOfWrongType_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := true
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 3);
    }

    @Test
    void variableInitializerMatchingDeclaredType_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 5
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void featureBoundExpressionOfWrongType_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                refers size: int = true
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 3);
    }

    @Test
    void havocOnVariable_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    havoc(value)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void havocOnFeature_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                refers size: int = 3
                redefine tran {
                    havoc(size)
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_ASSIGNMENT, 5);
    }

    @Test
    void forOverIntRange_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var total: int := 0
                redefine tran {
                    inline for (index in 1..5) {
                        total := total + index
                    }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void forOverScalarInt_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var total: int := 0
                redefine tran {
                    inline for (index in 5) {
                        total := total + 1
                    }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "for (index in 0..*)",
                "for (index in *..3)",
                "inline for (index in 0..<*)",
                "inline for choice (index in 0..*)"
            })
    void aLoopOverAnUnboundedRangeIsRejectedAtTheRange(String loop) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var total: int := 0
                redefine tran {
                    %s {
                        total := total + index
                    }
                }
            }
            """.formatted(loop), CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @Test
    void redefinedFeatureWithCompatibleType_passes() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Leaf {
            }
            class SpecialLeaf : Leaf {
            }
            class Base {
                contains leaf: Leaf[1]
            }
            class Child : Base {
                redefine contains leaf: SpecialLeaf[1]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void redefinedFeatureWithIncompatibleType_isRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Leaf {
            }
            class Other {
            }
            class Base {
                contains leaf: Leaf[1]
            }
            class Child : Base {
                redefine contains leaf: Other[1]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 10);
    }

    @Test
    void agBodyMustBeBoolean() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran {
                    value := 1
                }
                redefine prop {
                    return AG value
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 8);
    }

    @Test
    void stringArgumentOfAnAnnotationOnAVariablePasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            annotation Note(text: string)
            class Counter {
                @Note("a counter")
                var count: int := 0
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
    }

    @Test
    void redefinedPropertyMayNarrowTheReturnType() {
        var parsedPackage = parseHelper.parse("""
            package test
            abstract class Base {
                abstract prop value(): any
            }
            class Child : Base {
                redefine prop value(): int {
                    return 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void redefinedPropertyWithAnUnrelatedReturnTypeIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            abstract class Base {
                abstract prop value(): int
            }
            class Child : Base {
                redefine prop value(): bool {
                    return true
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void redefinitionMayNarrowParameterTypes() {
        var parsedPackage = parseHelper.parse("""
            package test
            abstract class Attribute {
                abstract tran set(value: any)
            }
            class IntegerAttribute : Attribute {
                var stored: int := 0
                redefine tran set(value: int) {
                    stored := value
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void efBodyMustBeBoolean() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var count: int := 0
                redefine prop {
                    return EF count
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @Test
    void inlineIfGuardMustBeBoolean() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var count: int := 0
                redefine tran {
                    inline if (1) {
                        count := 1
                    }
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @Test
    void unaryMinusOnABooleanIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var flag: bool := false
                var count: int := 0
                redefine tran {
                    count := -flag
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 6);
    }

    @Test
    void infinityIsNoValue() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var count: int := 0
                redefine tran {
                    count := *
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }
}
