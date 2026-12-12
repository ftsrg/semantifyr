/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.StaticEvaluationPositions;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.StaticEvaluationPositions.Position;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class StaticEvaluationPositionsTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private StaticEvaluationPositions staticEvaluationPositions;

    private WrappedOxstsPackage parsedPackage;

    @BeforeEach
    void parseHolder() {
        parsedPackage = parseHelper.parse("""
            package test
            annotation Limit(value: int)
            record Point {
                var x: int := 0
            }
            class Item {
            }
            class Holder {
                refers size: int = 3
                refers doubled: int = twice(6)
                contains items: Item[size - 1]
                @Limit(7)
                var count: int := 5
                var origin: Point := Point { x = 4 }
                prop twice(value: int): int {
                    return value * 2
                }
                prop below(static limit: int): bool {
                    return count < limit
                }
                redefine tran {
                    var local: int := count + 2
                    inline if (size > 8) {
                        count := local + 1
                    }
                    inline for (index in 1..size) {
                        count := index
                    }
                    for (other in 2..size) {
                        count := other
                    }
                    assume(below(9))
                    assume(longer(self, 11))
                }
            }
            pred longer(holder: Holder, limit: int) {
                size(holder) > limit
            }
            """);
        parsedPackage.assertNoResourceErrors();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "3         | FEATURE_BINDING",
                "size > 8  | INLINE_IF_GUARD",
                "1..size   | INLINE_FOR_RANGE",
                "5         | VARIABLE_INITIALIZER",
                "size - 1  | MULTIPLICITY_BOUND",
                "7         | ANNOTATION_ARGUMENT",
                "9         | STATIC_ARGUMENT",
                "11        | PATTERN_ARGUMENT",
            })
    void anOutermostExpressionInAStaticPositionHasThatPosition(String text, Position position) {
        var expression = expression(text);

        assertThat(staticEvaluationPositions.isOutermost(expression)).isTrue();
        assertThat(staticEvaluationPositions.positionOf(expression)).isEqualTo(position);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "count + 2",
                "local + 1",
                "2..size",
                "value * 2",
            })
    void anExpressionTheCompilerEvaluatesAtRunTimeHasNoPosition(String text) {
        assertThat(staticEvaluationPositions.positionOf(expression(text))).isNull();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "8 | INLINE_IF_GUARD",
                "4 | VARIABLE_INITIALIZER",
                "6 | FEATURE_BINDING",
            })
    void anOperandAFieldValueOrACallArgumentTakesThePositionOfItsOutermostExpression(String text, Position position) {
        var expression = expression(text);

        assertThat(staticEvaluationPositions.isOutermost(expression)).isFalse();
        assertThat(staticEvaluationPositions.positionOf(expression)).isEqualTo(position);
    }

    @Test
    void anAnnotationArgumentIsBoundToAConstant() {
        assertThat(Position.ANNOTATION_ARGUMENT.bound()).isEqualTo(Modality.CONSTANT);
    }

    private Expression expression(String text) {
        return EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), Expression.class).stream()
                .filter(expression -> {
                    return text.equals(NodeModelUtils.getTokenText(NodeModelUtils.findActualNodeFor(expression)));
                })
                .findFirst()
                .orElseThrow(() -> {
                    return new AssertionError("No expression " + text);
                });
    }
}
