/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.modality;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.ExpressionModalityEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SelfReference;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@InjectWithOxsts
public class ExpressionModalityEvaluatorTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ExpressionModalityEvaluatorProvider modalityEvaluatorProvider;

    @Test
    void literalInteger_isConstant() {
        var expression = firstInitializerOf("""
            package test
            class Holder { var value: int := 42 }
            """, "Holder", "value");

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.CONSTANT);
    }

    @Test
    void literalBoolean_isConstant() {
        var expression = firstInitializerOf("""
            package test
            class Holder { var value: bool := true }
            """, "Holder", "value");

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.CONSTANT);
    }

    @Test
    void enumLiteralReference_isConstant() {
        var expression = firstInitializerOf("""
            package test
            enum Color { Red, Green, Blue }
            class Holder { var color: Color := Color::Red }
            """, "Holder", "color");

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.CONSTANT);
    }

    @Test
    void recordLiteralOfConstants_isConstant() {
        var expression = firstInitializerOf("""
            package test
            record Point { var x: int := 0 var y: int := 0 }
            class Holder { var position: Point := Point { x = 1, y = -1 } }
            """, "Holder", "position");

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.CONSTANT);
    }

    @Test
    void recordLiteralReadingAVariable_isRuntime() {
        var expression = firstInitializerOf("""
            package test
            record Point { var x: int := 0 var y: int := 0 }
            class Holder {
                var level: int := 0
                var position: Point := Point { x = 1, y = level }
            }
            """, "Holder", "position");

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.RUNTIME);
    }

    @Test
    void featureReferenceInFeatureBound_isCompileTime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                refers size: int = 3
                refers twiceSize: int = size * 2
            }
            """);
        var expression =
                parsedPackage.classByName("Holder").featureByName("twiceSize").expression();

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.COMPILE_TIME);
    }

    @Test
    void patternCallOverAFeature_isCompileTime() {
        var parsedPackage = parse("""
            package test
            class Node {
                refers weight: int = 1
            }
            pred heavy(node: Node) {
                weight(node) > 1
            }
            class Holder {
                contains node: Node
                refers loaded: bool = heavy(node)
            }
            """);
        var expression =
                parsedPackage.classByName("Holder").featureByName("loaded").expression();

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.COMPILE_TIME);
    }

    @Test
    void bareSelfReference_isCompileTime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran { self.value := 1 }
            }
            """);
        var assignmentTarget = EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Holder").anonymousMain().eObject(), AssignmentOperation.class)
                .getFirst()
                .getReference();
        var bareSelf =
                EcoreUtil2.eAllOfType(assignmentTarget, SelfReference.class).getFirst();

        assertThat(modalityEvaluatorProvider.evaluate(bareSelf)).isEqualTo(Modality.COMPILE_TIME);
    }

    @Test
    void navigationToVariablePropagatesRuntime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran { self.value := 1 }
            }
            """);
        var assignmentTarget = EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Holder").anonymousMain().eObject(), AssignmentOperation.class)
                .getFirst()
                .getReference();
        var navigation = (NavigationSuffixExpression) assignmentTarget;

        assertThat(modalityEvaluatorProvider.evaluate(navigation)).isEqualTo(Modality.RUNTIME);
    }

    @Test
    void variableReference_isRuntime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var value: int := 0
                redefine tran { value := value + 1 }
            }
            """);
        var assignment = EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Holder").anonymousMain().eObject(), AssignmentOperation.class)
                .getFirst();

        assertThat(modalityEvaluatorProvider.evaluate(assignment.getExpression()))
                .isEqualTo(Modality.RUNTIME);
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = ';',
            value = {
                "amount: int; RUNTIME",
                "static amount: int; COMPILE_TIME",
            })
    void parameterReference_isRuntimeUnlessStatic(String parameter, Modality expected) {
        var parsedPackage = parse("""
            package test
            class Holder {
                var value: int := 0
                tran add(%s) {
                    value := amount
                }
            }
            """.formatted(parameter));
        var assignment = EcoreUtil2.eAllOfType(
                        parsedPackage
                                .classByName("Holder")
                                .namedTransition("add")
                                .eObject(),
                        AssignmentOperation.class)
                .getFirst();

        assertThat(modalityEvaluatorProvider.evaluate(assignment.getExpression()))
                .isEqualTo(expected);
    }

    @Test
    void indexingAVariable_isRuntime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var limits: int[2] := [3, 4]
                var value: int := 0
                redefine tran {
                    value := limits[1]
                }
            }
            """);
        var indexing = EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Holder").anonymousMain().eObject(), IndexingSuffixExpression.class)
                .getFirst();

        assertThat(modalityEvaluatorProvider.evaluate(indexing)).isEqualTo(Modality.RUNTIME);
    }

    @Test
    void booleanCombinatorPropagatesRuntime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var value: int := 0
                var flag: bool := false
                redefine tran { }
                redefine prop { return AG (value > 0 && flag) }
            }
            """);
        var property = parsedPackage.classByName("Holder").anonymousProperty().expression();

        assertThat(modalityEvaluatorProvider.evaluate(property)).isEqualTo(Modality.RUNTIME);
    }

    @Test
    void constantLiteralInInitValueIsConstant() {
        var expression = firstInitializerOf("""
            package test
            class Holder { var value: int := 0 }
            """, "Holder", "value");

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.CONSTANT);
    }

    @Test
    void temporalOperatorIsRuntime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                redefine tran { }
                redefine prop { return AG true }
            }
            """);
        var expression = parsedPackage.classByName("Holder").anonymousProperty().expression();

        assertThat(modalityEvaluatorProvider.evaluate(expression)).isEqualTo(Modality.RUNTIME);
    }

    @Test
    void ifThenElseWithConstantParts_isConstant() {
        var parsedPackage = parse("""
            package test
            class Holder {
                redefine tran {
                    var result: int := 0
                    result := if true then 1 else 2
                }
            }
            """);
        var ifThenElse = EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Holder").anonymousMain().eObject(), IfThenElse.class)
                .getFirst();

        assertThat(modalityEvaluatorProvider.evaluate(ifThenElse)).isEqualTo(Modality.CONSTANT);
    }

    @Test
    void ifThenElseWithRuntimeGuard_isRuntime() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var level: int := 0
                redefine tran {
                    var result: int := 0
                    result := if level > 0 then 1 else -1
                }
            }
            """);
        var ifThenElse = EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Holder").anonymousMain().eObject(), IfThenElse.class)
                .getFirst();

        assertThat(modalityEvaluatorProvider.evaluate(ifThenElse)).isEqualTo(Modality.RUNTIME);
    }

    @Test
    void loopVariableOfAnInlineFor_isCompileTime() {
        var guard = inlineIfGuardInsideALoop("inline for");

        assertThat(modalityEvaluatorProvider.evaluate(guard)).isEqualTo(Modality.COMPILE_TIME);
    }

    @Test
    void loopVariableOfARuntimeFor_isRuntime() {
        var guard = inlineIfGuardInsideALoop("for");

        assertThat(modalityEvaluatorProvider.evaluate(guard)).isEqualTo(Modality.RUNTIME);
    }

    @Test
    void featureComparisonAndFeatureRange_areCompileTime() {
        var parsedPackage = parse("""
            package test
            class Worker {
                var done: bool := false
            }
            class Factory {
                contains first: Worker[1]
                contains second: Worker[1]
                contains workers: Worker[2]
                redefine tran {
                    if (first == second) {
                        first.done := true
                    }
                    for (worker in workers) {
                        worker.done := true
                    }
                }
            }
            """);
        var transition = parsedPackage.classByName("Factory").anonymousMain().eObject();
        var guard =
                EcoreUtil2.eAllOfType(transition, IfOperation.class).getFirst().getGuard();
        var range =
                EcoreUtil2.eAllOfType(transition, ForOperation.class).getFirst().getRangeExpression();

        assertThat(modalityEvaluatorProvider.evaluate(guard)).isEqualTo(Modality.COMPILE_TIME);
        assertThat(modalityEvaluatorProvider.evaluate(range)).isEqualTo(Modality.COMPILE_TIME);
    }

    @Test
    void rangeWithARuntimeBound_isRuntime() {
        var parsedPackage = parse("""
            package test
            class Factory {
                var count: int := 0
                redefine tran {
                    for (index in 0..count) {
                        count := index
                    }
                }
            }
            """);
        var range = EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Factory").anonymousMain().eObject(), ForOperation.class)
                .getFirst()
                .getRangeExpression();

        assertThat(modalityEvaluatorProvider.evaluate(range)).isEqualTo(Modality.RUNTIME);
    }

    private Expression inlineIfGuardInsideALoop(String loopKeyword) {
        var parsedPackage = parse("""
            package test
            class Holder {
                var total: int := 0
                redefine tran {
                    %s (index in 1..3) {
                        inline if (index == 2) {
                            total := total + index
                        }
                    }
                }
            }
            """.formatted(loopKeyword));
        return EcoreUtil2.eAllOfType(
                        parsedPackage.classByName("Holder").anonymousMain().eObject(), InlineIfOperation.class)
                .getFirst()
                .getGuard();
    }

    private WrappedOxstsPackage parse(String source) {
        var parsedPackage = parseHelper.parse(source);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage;
    }

    private Expression firstInitializerOf(String source, String className, String variableName) {
        var parsedPackage = parse(source);
        var wrappedClass = parsedPackage.classByName(className);
        var initializer = wrappedClass.variableByName(variableName).initializer();
        assertThat(initializer)
                .as("variable '" + variableName + "' must have an initializer")
                .isNotNull();
        return initializer;
    }
}
