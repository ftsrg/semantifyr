/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RealEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class ConstantExpressionEvaluatorTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ConstantExpressionEvaluatorProvider constantExpressionEvaluatorProvider;

    @Test
    void rangeInclusiveEvaluatesToBothBounds() {
        var range = evaluateFirstRange("1..5");
        assertThat(range.getLowerBound()).isEqualTo(1);
        assertThat(range.getUpperBound()).isEqualTo(5);
    }

    @Test
    void rangeExclusiveEvaluatesWithoutUpperBound() {
        var range = evaluateFirstRange("1..<5");
        assertThat(range.getLowerBound()).isEqualTo(1);
        assertThat(range.getUpperBound()).isEqualTo(4);
    }

    @Test
    void rangeExclusiveWithEqualBoundsIsEmpty() {
        var range = evaluateFirstRange("2..<2");
        assertThat(range.getLowerBound()).isEqualTo(2);
        assertThat(range.getUpperBound()).isEqualTo(1);
    }

    @Test
    void rangeExclusiveFromZeroToZeroIsEmpty() {
        var range = evaluateFirstRange("0..<0");
        assertThat(range.getLowerBound()).isEqualTo(0);
        assertThat(range.getUpperBound()).isEqualTo(-1);
        assertThat(range.isBounded()).isTrue();
    }

    @Test
    void rangeFromMinusOneKeepsItsLowerBound() {
        var range = evaluateFirstRange("-1..1");
        assertThat(range.getLowerBound()).isEqualTo(-1);
        assertThat(range.getUpperBound()).isEqualTo(1);
        assertThat(range.isBounded()).isTrue();
    }

    @Test
    void rangeEndingAtMinusOneKeepsItsUpperBound() {
        var range = evaluateFirstRange("-3..-1");
        assertThat(range.getLowerBound()).isEqualTo(-3);
        assertThat(range.getUpperBound()).isEqualTo(-1);
        assertThat(range.isBounded()).isTrue();
    }

    @Test
    void rangeExclusiveBelowTheLeastIntIsEmpty() {
        var range = evaluateFirstRange("0..<-2147483647 - 1");
        assertThat(range.getUpperBound()).isEqualTo((long) Integer.MIN_VALUE - 1);
        assertThat(range.isBounded()).isTrue();
    }

    @Test
    void rangeExclusiveWithInfinityStaysUnbounded() {
        var range = evaluateFirstRange("1..<*");
        assertThat(range.getLowerBound()).isEqualTo(1);
        assertThat(range.getUpperBound()).isEqualTo(RangeEvaluation.INFINITY);
        assertThat(range.isBounded()).isFalse();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "2147483647 + 1",
                "-2147483647 - 2",
                "65536 * 65536",
                "-(-2147483647 - 1)",
                "(-2147483647 - 1) / -1",
            })
    void integerArithmeticBeyondTheEvaluatedIntegersHasNoConstantValue(String expressionText) {
        var initializer = parseTotalInitializer(expressionText);
        assertThatThrownBy(() -> constantExpressionEvaluatorProvider.evaluate(initializer))
                .isInstanceOf(EvaluationFailureException.class)
                .hasMessageContaining("outside the integers");
    }

    @Test
    void integerArithmeticReachingTheLeastIntEvaluates() {
        var initializer = parseTotalInitializer("-2147483647 - 1");
        assertThat(constantExpressionEvaluatorProvider.evaluate(initializer))
                .isEqualTo(new IntegerEvaluation(Integer.MIN_VALUE));
    }

    @Test
    void integerDivisionOfNonNegativeOperandsRoundsDown() {
        assertThat(constantExpressionEvaluatorProvider.evaluate(parseTotalInitializer("7 / 2")))
                .isEqualTo(new IntegerEvaluation(3));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1.5 + 2.25; 3.75",
                "0.1 + 0.2; 0.3",
                "1.0 - 2.5; -1.5",
                "2 * 1.5; 3.0",
                "7 / 2.0; 3.5",
                "1.0 / 8; 0.125",
                "-(0.5 * 3); -1.5",
            })
    void realArithmeticEvaluatesExactly(String expressionText, double expected) {
        assertThat(constantExpressionEvaluatorProvider.evaluate(parseRatioInitializer(expressionText)))
                .isEqualTo(new RealEvaluation(expected));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "1.0 / 3.0; no finite decimal form",
                "1.5 / 0.0; Division by zero",
                "1.0 / 0; Division by zero",
                "1.0E308 * 10.0; outside the reals",
                "1.0E-300 * 1.0E-300; outside the reals",
            })
    void realArithmeticWithoutAnExactValueHasNoConstantValue(String expressionText, String reason) {
        var initializer = parseRatioInitializer(expressionText);
        assertThatThrownBy(() -> {
                    constantExpressionEvaluatorProvider.evaluate(initializer);
                })
                .isInstanceOf(EvaluationFailureException.class)
                .hasMessageContaining(reason);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "0.1 + 0.2 == 0.3; true",
                "1.5 != 1.5; false",
                "1.5 < 2.0; true",
                "2.0 <= 2.0; true",
                "-1.5 > 1.0; false",
                "2.5 >= 3.0; false",
            })
    void realComparisonsEvaluate(String expressionText, boolean expected) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Host {
                var flag: bool := %s
            }
            """.formatted(expressionText));
        parsedPackage.assertNoResourceErrors();
        var initializer =
                parsedPackage.classByName("Host").variableByName("flag").initializer();
        assertThat(constantExpressionEvaluatorProvider.evaluate(initializer))
                .isEqualTo(new BooleanEvaluation(expected));
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "true && false; false",
                "true && true; true",
                "false || true; true",
                "false || false; false",
                "true ^^ true; false",
                "true ^^ false; true",
                "!true; false",
                "true == false; false",
                "true != false; true",
            })
    void booleanOperatorsOnConstantsEvaluate(String expressionText, boolean expected) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Host {
                var flag: bool := %s
            }
            """.formatted(expressionText));
        parsedPackage.assertNoResourceErrors();
        var initializer =
                parsedPackage.classByName("Host").variableByName("flag").initializer();
        assertThat(constantExpressionEvaluatorProvider.evaluate(initializer))
                .isEqualTo(new BooleanEvaluation(expected));
    }

    @Test
    void divisorsOfConstantsEvaluateToTheirValue() {
        assertThat(constantExpressionEvaluatorProvider.evaluate(parseInitializerBesideAVariable("(2 - 2)")))
                .isEqualTo(new IntegerEvaluation(0));
        assertThat(constantExpressionEvaluatorProvider.evaluate(parseInitializerBesideAVariable("0.0")))
                .isEqualTo(new RealEvaluation(0.0));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "divisor",
                "(divisor - divisor)",
            })
    void divisorsReadingTheStateHaveNoConstantValue(String expressionText) {
        var initializer = parseInitializerBesideAVariable(expressionText);

        assertThatThrownBy(() -> {
                    constantExpressionEvaluatorProvider.evaluate(initializer);
                })
                .isInstanceOf(EvaluationFailureException.class);
    }

    private Expression parseInitializerBesideAVariable(String expressionText) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Host {
                var divisor: int := 0
                var result: real := %s
            }
            """.formatted(expressionText));
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.classByName("Host").variableByName("result").initializer();
    }

    private Expression parseTotalInitializer(String expressionText) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Host {
                var total: int := %s
            }
            """.formatted(expressionText));
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.classByName("Host").variableByName("total").initializer();
    }

    private Expression parseRatioInitializer(String expressionText) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Host {
                var ratio: real := %s
            }
            """.formatted(expressionText));
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.classByName("Host").variableByName("ratio").initializer();
    }

    private RangeEvaluation evaluateFirstRange(String rangeText) {
        var parsedPackage = parseHelper.parse("""
            package test
            class Host {
                var total: int := 0
                redefine tran {
                    inline for (index in %s) {
                        total := total + 1
                    }
                }
            }
            """.formatted(rangeText));
        parsedPackage.assertNoResourceErrors();
        var ranges = EcoreUtil2.eAllOfType(
                parsedPackage.classByName("Host").anonymousMain().eObject(), RangeExpression.class);
        assertThat(ranges).hasSize(1);
        var evaluation = constantExpressionEvaluatorProvider.evaluate(ranges.getFirst());
        assertThat(evaluation).isInstanceOf(RangeEvaluation.class);
        return (RangeEvaluation) evaluation;
    }
}
