/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.serializer;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.serializer.ISerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class IfThenElseSerializationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ISerializer serializer;

    @ParameterizedTest
    @ValueSource(
            strings = {
                "(if guard then 1 else 2) == 3",
                "(if guard then 1 else 2) + 3 == 4",
                "(if guard then 1 else 2) < 3",
                "(if guard then 1 else 2)..3 == 4",
                "(if guard then guard else guard) && guard",
                "guard && (if guard then guard else guard)",
                "if guard then (if guard then 1 else 2) == 3 else 4 == 5",
            })
    void parsedTreeRoundTrips(String expression) {
        var original = parseHelper.parse(template(expression));
        original.assertNoResourceErrors();

        var reparsed = parseHelper.parse(serializer.serialize(original.getOxstsPackage()));
        reparsed.assertNoResourceErrors();

        assertThat(EcoreUtil.equals(original.getOxstsPackage(), reparsed.getOxstsPackage()))
                .isTrue();
    }

    @Test
    void builtTreeKeepsIfThenElseAsLeftOperand() {
        var factory = OxstsFactory.eINSTANCE;
        var ifThenElse = factory.createIfThenElse();
        ifThenElse.setGuard(booleanLiteral(factory, true));
        ifThenElse.setThen(integerLiteral(factory, 1));
        ifThenElse.setElse(integerLiteral(factory, 2));
        var comparison = factory.createComparisonOperator();
        comparison.setLeft(ifThenElse);
        comparison.setOp(ComparisonOp.EQ);
        comparison.setRight(integerLiteral(factory, 3));

        var reparsed = parseHelper.parse(template(serializer.serialize(comparison)));
        reparsed.assertNoResourceErrors();

        var reparsedComparison = EcoreUtil2.eAllOfType(reparsed.getOxstsPackage(), ComparisonOperator.class)
                .getFirst();
        assertThat(reparsedComparison.getLeft()).isInstanceOf(IfThenElse.class);
    }

    @Test
    void builtTreeKeepsIfThenElseAsRightOperandOfSumBeforeComparison() {
        var sum = sumWithIfThenElse();
        var comparison = OxstsFactory.eINSTANCE.createComparisonOperator();
        comparison.setLeft(sum);
        comparison.setOp(ComparisonOp.EQ);
        comparison.setRight(integerLiteral(OxstsFactory.eINSTANCE, 7));

        var reparsed = parseHelper.parse(template(serializer.serialize(comparison)));
        reparsed.assertNoResourceErrors();

        var reparsedComparison = EcoreUtil2.eAllOfType(reparsed.getOxstsPackage(), ComparisonOperator.class)
                .getFirst();
        assertThat(((ArithmeticBinaryOperator) reparsedComparison.getLeft()).getRight())
                .isInstanceOf(IfThenElse.class);
    }

    @Test
    void builtTreeKeepsIfThenElseAsRightOperandOfSumBeforeSum() {
        var outer = OxstsFactory.eINSTANCE.createArithmeticBinaryOperator();
        outer.setLeft(sumWithIfThenElse());
        outer.setOp(ArithmeticOp.ADD);
        outer.setRight(integerLiteral(OxstsFactory.eINSTANCE, 5));

        var reparsed = parseHelper.parse(template(serializer.serialize(outer)));
        reparsed.assertNoResourceErrors();

        var reparsedOuter = EcoreUtil2.eAllOfType(reparsed.getOxstsPackage(), ArithmeticBinaryOperator.class)
                .getFirst();
        assertThat(((ArithmeticBinaryOperator) reparsedOuter.getLeft()).getRight())
                .isInstanceOf(IfThenElse.class);
    }

    private ArithmeticBinaryOperator sumWithIfThenElse() {
        var factory = OxstsFactory.eINSTANCE;
        var ifThenElse = factory.createIfThenElse();
        ifThenElse.setGuard(booleanLiteral(factory, true));
        ifThenElse.setThen(integerLiteral(factory, 1));
        ifThenElse.setElse(integerLiteral(factory, 2));
        var sum = factory.createArithmeticBinaryOperator();
        sum.setLeft(integerLiteral(factory, 4));
        sum.setOp(ArithmeticOp.ADD);
        sum.setRight(ifThenElse);
        return sum;
    }

    private Expression booleanLiteral(OxstsFactory factory, boolean value) {
        var literal = factory.createLiteralBoolean();
        literal.setValue(value);
        return literal;
    }

    private Expression integerLiteral(OxstsFactory factory, int value) {
        var literal = factory.createLiteralInteger();
        literal.setValue(value);
        return literal;
    }

    private String template(String expression) {
        return """
            package test
            class Host {
                var guard: bool := true
                var result: bool := true
                redefine tran {
                    result := %s
                }
            }
            """.formatted(expression);
    }
}
