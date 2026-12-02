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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralNothing;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralReal;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralString;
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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.UnaryOp;
import java.util.List;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PatternSyntaxTest {

    private static final String NODE = """
            package test

            enum Color {
                Red,
                Green,
            }

            class Node {
                refers next: Node[0..*]
                refers weight: int = 1
                refers ratio: real = 0.5
                refers on: bool = true
                refers label: string = "x"
                refers color: Color = Color::Red
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void aPackageDeclaresPredicatesAndErrorPredicatesWithTypedParameters() {
        var declarations = parse("""
                pred heavy(node: Node, limit: int) {
                    weight(node, limit)
                }

                error pred light(node: Node) {
                    weight(node) < 1
                }
                """);

        var heavy = (PatternDeclaration) declarations.get(2);
        assertThat(heavy.isError()).isFalse();
        assertThat(heavy.getParameters())
                .extracting(parameter -> parameter.getName() + ": "
                        + parameter.getTypeSpecification().getDomain().getName())
                .containsExactly("node: Node", "limit: int");
        assertThat(((PatternDeclaration) declarations.get(3)).isError()).isTrue();
    }

    @Test
    void aBodyIsBlocksOfLiteralsJoinedByOr() {
        var declarations = parse("""
                pred linked(source: Node, target: Node) {
                    next(source, target)
                    source != target
                } or {
                    next(target, source)
                }
                """);

        var bodies = ((PatternDeclaration) declarations.get(2)).getBodies();
        assertThat(bodies).hasSize(2);
        assertThat(bodies.get(0).getLiterals()).hasSize(2);
        assertThat(bodies.get(1).getLiterals()).hasSize(1);
    }

    @Test
    void aLiteralIsACallANegatedCallAClosureOrAComparison() {
        var literals = firstBlockOf(parse("""
                pred loop(node: Node) {
                    Node(node)
                    !Node::next(node, _)
                    next+(node, other)
                    node == other
                }
                """));

        var call = (PatternAtom) literals.get(0);
        assertThat(call.getSymbol()).isInstanceOf(ClassDeclaration.class);
        var negated = (PatternAtom) literals.get(1);
        assertThat(negated.isNegated()).isTrue();
        assertThat(negated.getSymbol()).isInstanceOf(FeatureDeclaration.class);
        assertThat(negated.getArguments())
                .extracting(PatternVariable::getVariable)
                .containsExactly("node", "_");
        assertThat(((PatternAtom) literals.get(2)).isTransitiveClosure()).isTrue();
        assertThat(((PatternComparison) literals.get(3)).getOp()).isEqualTo(ComparisonOp.EQ);
    }

    @Test
    void aTermIsAValueReadArithmeticASignOrAnAggregation() {
        var literals = firstBlockOf(parse("""
                pred heavy(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) * 2 - 1 >= -limit
                    count { next(node, _) } < sum { next(node, other) -> weight(other) }
                    min { next(node, other) -> weight(other) } <= max { next(node, other) -> weight(other) }
                }
                """));

        var arithmetic = (PatternComparison) literals.get(1);
        assertThat(arithmetic.getOp()).isEqualTo(ComparisonOp.GREATER_EQ);
        var difference = (PatternArithmetic) arithmetic.getLeft();
        assertThat(difference.getOp()).isEqualTo(ArithmeticOp.SUB);
        assertThat(((PatternArithmetic) difference.getLeft()).getOp()).isEqualTo(ArithmeticOp.MUL);
        assertThat(((PatternUnary) arithmetic.getRight()).getOp()).isEqualTo(UnaryOp.MINUS);
        var counted = (PatternComparison) literals.get(2);
        assertThat(aggregatorOf(counted.getLeft())).isEqualTo(PatternAggregator.COUNT);
        assertThat(aggregatorOf(counted.getRight())).isEqualTo(PatternAggregator.SUM);
        var extremes = (PatternComparison) literals.get(3);
        assertThat(aggregatorOf(extremes.getLeft())).isEqualTo(PatternAggregator.MIN);
        assertThat(aggregatorOf(extremes.getRight())).isEqualTo(PatternAggregator.MAX);
    }

    @Test
    void valuesAreWrittenWithTheLiteralsOfTheLanguage() {
        var literals = firstBlockOf(parse("""
                pred odd(node: Node) {
                    weight(node) > 1
                    ratio(node) < 2e3
                    ratio(node) != 1.5
                    on(node) == false
                    label(node) != "x"
                    color(node) == Color::Green
                    weight(node) != nothing
                }
                """));

        assertThat(constantOf(literals.get(0))).isInstanceOf(LiteralInteger.class);
        assertThat(constantOf(literals.get(1))).isInstanceOf(LiteralReal.class);
        assertThat(constantOf(literals.get(2))).isInstanceOf(LiteralReal.class);
        assertThat(constantOf(literals.get(3))).isInstanceOf(LiteralBoolean.class);
        assertThat(constantOf(literals.get(4))).isInstanceOf(LiteralString.class);
        assertThat(((ElementReference) constantOf(literals.get(5))).getElement().getName())
                .isEqualTo("Green");
        assertThat(constantOf(literals.get(6))).isInstanceOf(LiteralNothing.class);
    }

    @Test
    void aClassDeclaresErrorPredicatesAndFeaturesDerivedByPatterns() {
        var declarations = parse("""
                class Hub {
                    contains nodes: Node[0..*]

                    derived refers heavy: Node[0..*] {
                        nodes(self, heavy)
                        weight(heavy) > 1
                    }

                    error pred crowded() {
                        count { nodes(self, _) } > 2
                    }
                }
                """);

        var hub = (ClassDeclaration) declarations.get(2);
        var derived = (FeatureDeclaration) hub.getMembers().get(1);
        assertThat(derived.getBodies()).hasSize(1);
        assertThat(((PatternAtom) derived.getBodies().getFirst().getLiterals().getFirst()).getArguments())
                .extracting(PatternVariable::getVariable)
                .containsExactly("self", "heavy");
        var invariant = (PatternDeclaration) hub.getMembers().get(2);
        assertThat(invariant.isError()).isTrue();
        assertThat(invariant.getParameters()).isEmpty();
    }

    @Test
    void aPlusBeforeANameAndACommaIsAClosureAndAnyOtherAnAddition() {
        var declarations = parse("""
                pred reaches(source: Node, target: Node) {
                    next+(source, target)
                }

                pred heavier(node: Node, limit: int) {
                    weight(node, value)
                    value + (limit) > 2
                }
                """);

        var closure = (PatternAtom) firstBlockOf(declarations.subList(2, 3)).getFirst();
        assertThat(closure.isTransitiveClosure()).isTrue();
        var sum = (PatternComparison) ((PatternDeclaration) declarations.get(3))
                .getBodies()
                .getFirst()
                .getLiterals()
                .get(1);
        assertThat(((PatternArithmetic) sum.getLeft()).getOp()).isEqualTo(ArithmeticOp.ADD);
    }

    @Test
    void aParenthesisAfterABareNameCallsTheName() {
        var parsedPackage = parseHelper.parse(NODE + """
                pred called(node: Node, other: Node) {
                    next(node, other)
                    node == next
                    (other)
                }
                """);

        var literals = ((PatternDeclaration)
                        parsedPackage.getOxstsPackage().getDeclarations().get(2))
                .getBodies()
                .getFirst()
                .getLiterals();
        assertThat(literals).hasSize(2);
        assertThat(((PatternComparison) literals.get(1)).getRight()).isInstanceOf(PatternAtom.class);
    }

    @Test
    void aLiteralStartingWithASignDoesNotParse() {
        var parsedPackage = parseHelper.parse(NODE + """
                pred signed(node: Node, limit: int) {
                    -limit < weight(node)
                }
                """);

        assertThat(parsedPackage.getOxstsPackage().eResource().getErrors()).isNotEmpty();
    }

    @Test
    void aSignAfterATermContinuesIt() {
        var literals = firstBlockOf(parse("""
                pred lowered(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) > limit
                    - 1
                }
                """));

        assertThat(literals).hasSize(2);
        assertThat(((PatternArithmetic) ((PatternComparison) literals.get(1)).getRight()).getOp())
                .isEqualTo(ArithmeticOp.SUB);
    }

    @Test
    void aParenthesizedTermAfterABareNameThatReadsAsNoArgumentsStartsALiteral() {
        var literals = firstBlockOf(parse("""
                pred grouped(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) > limit
                    (limit + 1) > 2
                }
                """));

        assertThat(literals).hasSize(3);
        assertThat(((PatternComparison) literals.get(2)).getLeft()).isInstanceOf(PatternArithmetic.class);
    }

    private List<Declaration> parse(String patterns) {
        var parsedPackage = parseHelper.parse(NODE + patterns);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.getOxstsPackage().getDeclarations();
    }

    private static List<PatternExpression> firstBlockOf(List<Declaration> declarations) {
        var pattern = declarations.stream()
                .filter(PatternDeclaration.class::isInstance)
                .map(PatternDeclaration.class::cast)
                .findFirst()
                .orElseThrow();
        return pattern.getBodies().getFirst().getLiterals();
    }

    private static PatternAggregator aggregatorOf(PatternExpression expression) {
        return ((PatternAggregation) expression).getAggregator();
    }

    private static Object constantOf(PatternExpression literal) {
        return ((PatternConstant) ((PatternComparison) literal).getRight()).getValue();
    }
}
