/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.syntax;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralNothing;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralReal;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralString;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import java.util.List;
import org.eclipse.xtext.resource.SaveOptions;
import org.eclipse.xtext.serializer.ISerializer;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PatternSyntaxTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ISerializer serializer;

    @Test
    void everyLiteralOfAPackagePatternParses() {
        var parsedPackage = parseHelper.parse("""
                package test

                class Node {
                    refers next: Node[0..*]
                    refers weight: int = 1
                }

                pred branch(node: Node, limit: int) {
                    next(node, other)
                    !Node::next+(other, node)
                    node != other
                    weight(node, limit)
                } or {
                    next(node, _)
                    weight(node, limit)
                    count { next(node, _) } >= weight(node) * 2 - 1
                    max { next(node, target) -> weight(target) } > -(limit + 1) / 2
                    sum { next(node, target) -> weight(target) } <= limit
                }

                class Queue {
                    contains messages: Node[0..*]

                    derived refers heavy: Node[0..*] {
                        messages(self, heavy)
                        weight(heavy) > 1
                    }

                    error pred crowded() {
                        count { messages(self, _) } > 2
                    }
                }
                """);

        parsedPackage.assertNoResourceErrors();
        var pattern = (PatternDeclaration)
                parsedPackage.getOxstsPackage().getDeclarations().get(1);
        assertThat(pattern.isError()).isFalse();
        assertThat(pattern.getParameters())
                .extracting(parameter ->
                        parameter.getTypeSpecification().getDomain().getName())
                .containsExactly("Node", "int");
        assertThat(pattern.getBodies()).hasSize(2);
        var first = pattern.getBodies().get(0).getLiterals();
        var closure = (PatternAtom) first.get(1);
        assertThat(closure.isNegated()).isTrue();
        assertThat(closure.isTransitiveClosure()).isTrue();
        assertThat(((PatternComparison) first.get(2)).getOp()).isEqualTo(ComparisonOp.NOT_EQ);
        assertThat(((PatternAtom) first.get(3)).getArguments())
                .extracting(PatternVariable::getVariable)
                .containsExactly("node", "limit");
        var second = pattern.getBodies().get(1).getLiterals();
        var counted = (PatternComparison) second.get(2);
        assertThat(((PatternAggregation) counted.getLeft()).getAggregator()).isEqualTo(PatternAggregator.COUNT);
        assertThat(((PatternArithmetic) counted.getRight()).getOp()).isEqualTo(ArithmeticOp.SUB);
        var maximum = (PatternComparison) second.get(3);
        assertThat(((PatternAggregation) maximum.getLeft()).getAggregator()).isEqualTo(PatternAggregator.MAX);
        var quotient = (PatternArithmetic) maximum.getRight();
        assertThat(quotient.getOp()).isEqualTo(ArithmeticOp.DIV);
        assertThat(quotient.getLeft()).isInstanceOf(PatternUnary.class);
        var summed = (PatternComparison) second.get(4);
        assertThat(((PatternAggregation) summed.getLeft()).getAggregator()).isEqualTo(PatternAggregator.SUM);
        var queue = (ClassDeclaration)
                parsedPackage.getOxstsPackage().getDeclarations().get(2);
        assertThat(((FeatureDeclaration) queue.getMembers().get(1)).getBodies()).hasSize(1);
        var invariant = (PatternDeclaration) queue.getMembers().get(2);
        assertThat(invariant.isError()).isTrue();
        assertThat(invariant.getParameters()).isEmpty();
    }

    @Test
    void aPlusBeforeANameAndACommaIsAClosureAndAnyOtherAnAddition() {
        var parsedPackage = parseHelper.parse("""
                package test

                class Node {
                    refers next: Node[0..*]
                    refers weight: int = 1
                }

                pred reaches(source: Node, target: Node) {
                    next+(source, target)
                }

                pred heavier(node: Node, limit: int) {
                    weight(node, value)
                    value + (limit) > 2
                    limit == 1
                }
                """);

        parsedPackage.assertNoResourceErrors();
        var declarations = parsedPackage.getOxstsPackage().getDeclarations();
        var closure = (PatternAtom) ((PatternDeclaration) declarations.get(1))
                .getBodies()
                .getFirst()
                .getLiterals()
                .getFirst();
        assertThat(closure.isTransitiveClosure()).isTrue();
        var sum = (PatternComparison) ((PatternDeclaration) declarations.get(2))
                .getBodies()
                .getFirst()
                .getLiterals()
                .get(1);
        assertThat(((PatternArithmetic) sum.getLeft()).getOp()).isEqualTo(ArithmeticOp.ADD);
    }

    // a closure the model gains has no text to reuse, so the serializer writes its token
    @Test
    void aClosureTheModelGainsIsWrittenWithItsPlus() {
        var parsedPackage = parseHelper.parse("""
                package test

                class Node {
                    refers next: Node[0..*]
                }

                pred reaches(source: Node, target: Node) {
                    next+(source, target)
                }
                """);
        var clause = ((PatternDeclaration)
                        parsedPackage.getOxstsPackage().getDeclarations().get(1))
                .getBodies()
                .getFirst();
        var added = OxstsFactory.eINSTANCE.createPatternAtom();
        added.setSymbol(((PatternAtom) clause.getLiterals().getFirst()).getSymbol());
        added.setTransitiveClosure(true);
        for (var name : List.of("target", "source")) {
            var argument = OxstsFactory.eINSTANCE.createPatternVariable();
            argument.setVariable(name);
            added.getArguments().add(argument);
        }
        clause.getLiterals().add(added);

        var serialized =
                serializer.serialize(clause, SaveOptions.newBuilder().format().getOptions());

        assertThat(serialized).contains("next+(target, source)");
    }

    @Test
    void aSignAfterATermContinuesItAndAParenthesisAfterANameCallsIt() {
        var parsedPackage = parseHelper.parse("""
                package test

                class Node {
                    refers weight: int = 1
                }

                pred lowered(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) > limit
                    - 1
                }

                pred called(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) > weight
                    (node)
                }
                """);

        var declarations = parsedPackage.getOxstsPackage().getDeclarations();
        var lowered = ((PatternDeclaration) declarations.get(1))
                .getBodies()
                .getFirst()
                .getLiterals();
        assertThat(lowered).hasSize(2);
        assertThat(((PatternArithmetic) ((PatternComparison) lowered.get(1)).getRight()).getOp())
                .isEqualTo(ArithmeticOp.SUB);
        var called = ((PatternDeclaration) declarations.get(2))
                .getBodies()
                .getFirst()
                .getLiterals();
        assertThat(called).hasSize(2);
        assertThat(((PatternComparison) called.get(1)).getRight()).isInstanceOf(PatternAtom.class);
    }

    @Test
    void valuesAreWrittenWithTheLiteralsOfTheLanguage() {
        var parsedPackage = parseHelper.parse("""
                package test

                enum Color {
                    Red,
                    Green,
                }

                class Lamp {
                    refers brightness: real = 1.5
                    refers on: bool = true
                    refers label: string = "lamp"
                    refers color: Color = Color::Red
                    refers rating: int = 1
                }

                error pred odd(lamp: Lamp) {
                    brightness(lamp) < 2e3
                    on(lamp) == false
                    label(lamp) != "x"
                    color(lamp) == Color::Green
                    rating(lamp) != nothing
                    rating(lamp) > 1
                }
                """);

        parsedPackage.assertNoResourceErrors();
        var pattern = (PatternDeclaration)
                parsedPackage.getOxstsPackage().getDeclarations().get(2);
        assertThat(pattern.isError()).isTrue();
        var literals = pattern.getBodies().getFirst().getLiterals();
        assertThat(constantOf(literals.get(0))).isInstanceOf(LiteralReal.class);
        assertThat(constantOf(literals.get(1))).isInstanceOf(LiteralBoolean.class);
        assertThat(constantOf(literals.get(2))).isInstanceOf(LiteralString.class);
        assertThat(((ElementReference) constantOf(literals.get(3))).getElement().getName())
                .isEqualTo("Green");
        assertThat(constantOf(literals.get(4))).isInstanceOf(LiteralNothing.class);
        assertThat(((LiteralInteger) constantOf(literals.get(5))).getValue()).isEqualTo(1);
    }

    private static Object constantOf(PatternExpression literal) {
        return ((PatternConstant) ((PatternComparison) literal).getRight()).getValue();
    }
}
