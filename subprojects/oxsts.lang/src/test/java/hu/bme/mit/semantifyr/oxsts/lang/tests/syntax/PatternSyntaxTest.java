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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AggregationOp;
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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.UnaryOp;
import java.util.List;
import org.eclipse.xtext.resource.XtextSyntaxDiagnostic;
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
                .extracting(parameter -> {
                    return parameter.getName() + ": "
                            + parameter.getTypeSpecification().getDomain().getName();
                })
                .containsExactly("node: Node", "limit: int");
        assertThat(((PatternDeclaration) declarations.get(3)).isError()).isTrue();
    }

    @Test
    void anErrorAndAWarningPredicateOfAPackageOrAClassTakeAMessage() {
        var declarations = parse("""
                error pred light(node: Node) "A node weighs nothing" {
                    weight(node) < 1
                }

                warning pred heavy(node: Node) "A node is heavy" {
                    weight(node) > 1
                }

                class Hub {
                    contains nodes: Node[0..*]

                    error pred crowded() "A hub is crowded" {
                        count { nodes(self, _) } > 2
                    }

                    warning pred empty() "A hub is empty" {
                        !nodes(self, _)
                    }

                    warning pred single() {
                        count { nodes(self, _) } == 1
                    }
                }
                """);

        var light = (PatternDeclaration) declarations.get(2);
        assertThat(light.isError()).isTrue();
        assertThat(light.isWarning()).isFalse();
        assertThat(light.getMessage()).isEqualTo("A node weighs nothing");
        var heavy = (PatternDeclaration) declarations.get(3);
        assertThat(heavy.isError()).isFalse();
        assertThat(heavy.isWarning()).isTrue();
        assertThat(heavy.getMessage()).isEqualTo("A node is heavy");
        var members = ((ClassDeclaration) declarations.get(4)).getMembers();
        var crowded = (PatternDeclaration) members.get(1);
        assertThat(crowded.isError()).isTrue();
        assertThat(crowded.getMessage()).isEqualTo("A hub is crowded");
        var empty = (PatternDeclaration) members.get(2);
        assertThat(empty.isWarning()).isTrue();
        assertThat(empty.getMessage()).isEqualTo("A hub is empty");
        var single = (PatternDeclaration) members.get(3);
        assertThat(single.isWarning()).isTrue();
        assertThat(single.getMessage()).isNull();
    }

    @Test
    void errorAndWarningAreNamesToo() {
        var declarations = parse("""
                class Lamp {
                    refers error: bool = false
                    refers warning: bool = true

                    error pred error() {
                        error(self)
                    }

                    warning pred warning() {
                        warning(self)
                    }
                }

                warning pred warning(warning: Lamp) {
                    Lamp::warning(warning)
                }
                """);

        assertThat(((ClassDeclaration) declarations.get(2)).getMembers())
                .extracting(member -> {
                    return member.getName();
                })
                .containsExactly("error", "warning", "error", "warning");
        var warning = (PatternDeclaration) declarations.get(3);
        assertThat(warning.getName()).isEqualTo("warning");
        assertThat(warning.getParameters().getFirst().getName()).isEqualTo("warning");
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
        var declarations = parse("""
                pred loop(node: Node) {
                    Node(node)
                    !Node::next(node, _)
                    next+(node, other)
                    node == other
                }
                """);
        var literals = literalsOfFirstPattern(declarations);

        assertThat(literals.get(0)).isInstanceOf(PatternAtom.class);
        var negated = (PatternAtom) literals.get(1);
        assertThat(negated.isNegated()).isTrue();
        assertThat(namesOf(negated)).containsExactly("node", "_");
        assertThat(((PatternAtom) literals.get(2)).isTransitiveClosure()).isTrue();
        assertThat(((PatternComparison) literals.get(3)).getOp()).isEqualTo(ComparisonOp.EQ);
    }

    @Test
    void theArgumentsOfACallTakeATrailingComma() {
        var declarations = parse("""
                pred linked(source: Node, target: Node) {
                    next(
                        source,
                        target,
                    )
                }
                """);
        var literals = literalsOfFirstPattern(declarations);

        assertThat(namesOf((PatternAtom) literals.getFirst())).containsExactly("source", "target");
    }

    @Test
    void aTermIsAValueReadArithmeticASignOrAnAggregation() {
        var declarations = parse("""
                pred heavy(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) * 2 - 1 >= -limit
                    count { next(node, _) } < sum { next(node, other) -> weight(other) }
                    min { next(node, other) -> weight(other) } <= max { next(node, other) -> weight(other) }
                }
                """);
        var literals = literalsOfFirstPattern(declarations);

        var arithmetic = (PatternComparison) literals.get(1);
        assertThat(arithmetic.getOp()).isEqualTo(ComparisonOp.GREATER_EQ);
        var difference = (PatternArithmetic) arithmetic.getLeft();
        assertThat(difference.getOp()).isEqualTo(ArithmeticOp.SUB);
        assertThat(((PatternArithmetic) difference.getLeft()).getOp()).isEqualTo(ArithmeticOp.MUL);
        assertThat(((PatternUnary) arithmetic.getRight()).getOp()).isEqualTo(UnaryOp.MINUS);
        var counted = (PatternComparison) literals.get(2);
        assertThat(operatorOf(counted.getLeft())).isEqualTo(AggregationOp.COUNT);
        assertThat(operatorOf(counted.getRight())).isEqualTo(AggregationOp.SUM);
        var extremes = (PatternComparison) literals.get(3);
        assertThat(operatorOf(extremes.getLeft())).isEqualTo(AggregationOp.MIN);
        assertThat(operatorOf(extremes.getRight())).isEqualTo(AggregationOp.MAX);
    }

    @Test
    void valuesAreWrittenWithTheLiteralsOfTheLanguage() {
        var declarations = parse("""
                pred odd(node: Node) {
                    weight(node) > 1
                    ratio(node) < 2e3
                    ratio(node) != 1.5
                    on(node) == false
                    label(node) != "x"
                    color(node) == Color::Green
                    weight(node) != nothing
                }
                """);
        var literals = literalsOfFirstPattern(declarations);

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
        assertThat(namesOf((PatternAtom)
                        derived.getBodies().getFirst().getLiterals().getFirst()))
                .containsExactly("self", "heavy");
        var invariant = (PatternDeclaration) hub.getMembers().get(2);
        assertThat(invariant.isError()).isTrue();
        assertThat(invariant.getParameters()).isEmpty();
    }

    @Test
    void aFeatureDerivedByAPatternTakesOneBlockWithoutOr() {
        var parsedPackage = parseHelper.parse(NODE + """
                class Hub {
                    contains nodes: Node[0..*]

                    derived refers linked: Node[0..*] {
                        nodes(self, linked)
                    } or {
                        next(self, linked)
                    }
                }
                """);

        assertThat(parsedPackage.getResourceErrors()).hasAtLeastOneElementOfType(XtextSyntaxDiagnostic.class);
    }

    @Test
    void anEmptyBlockAfterAFeatureHoldsItsInnerFeaturesAndAfterAPredicateIsAnEmptyPatternBlock() {
        var declarations = parse("""
                class Hub {
                    refers far: Node[0..*] {}

                    error pred crowded() {}
                }
                """);

        var hub = (ClassDeclaration) declarations.get(2);
        var far = (FeatureDeclaration) hub.getMembers().get(0);
        assertThat(far.getBodies()).isEmpty();
        assertThat(far.getInnerFeatures()).isEmpty();
        var crowded = (PatternDeclaration) hub.getMembers().get(1);
        assertThat(crowded.getBodies()).hasSize(1);
        assertThat(crowded.getBodies().getFirst().getLiterals()).isEmpty();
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

        var closure =
                (PatternAtom) literalsOfFirstPattern(declarations.subList(2, 3)).getFirst();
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
    void aSemicolonEndsALiteralSoAParenthesisAfterItStartsTheNext() {
        var declarations = parse("""
                pred separated(node: Node, limit: int) {
                    weight(node, limit);
                    weight(node) > limit;
                    (limit + 1) > 2
                }
                """);
        var literals = literalsOfFirstPattern(declarations);

        assertThat(literals).hasSize(3);
        assertThat(((PatternComparison) literals.get(1)).getRight()).isInstanceOf(PatternVariableReference.class);
        assertThat(((PatternComparison) literals.get(2)).getLeft()).isInstanceOf(PatternArithmetic.class);
    }

    @Test
    void aLiteralStartingWithASignDoesNotParse() {
        var parsedPackage = parseHelper.parse(NODE + """
                pred signed(node: Node, limit: int) {
                    -limit < weight(node)
                }
                """);

        assertThat(parsedPackage.getResourceErrors()).hasAtLeastOneElementOfType(XtextSyntaxDiagnostic.class);
    }

    @Test
    void aSignAfterATermContinuesIt() {
        var declarations = parse("""
                pred lowered(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) > limit
                    - 1
                }
                """);
        var literals = literalsOfFirstPattern(declarations);

        assertThat(literals).hasSize(2);
        assertThat(((PatternArithmetic) ((PatternComparison) literals.get(1)).getRight()).getOp())
                .isEqualTo(ArithmeticOp.SUB);
    }

    private List<Declaration> parse(String patterns) {
        var parsedPackage = parseHelper.parse(NODE + patterns);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.getOxstsPackage().getDeclarations();
    }

    private static List<PatternExpression> literalsOfFirstPattern(List<Declaration> declarations) {
        var pattern = declarations.stream()
                .filter(PatternDeclaration.class::isInstance)
                .map(PatternDeclaration.class::cast)
                .findFirst()
                .orElseThrow();
        return pattern.getBodies().getFirst().getLiterals();
    }

    private static AggregationOp operatorOf(PatternExpression expression) {
        return ((PatternAggregation) expression).getOp();
    }

    private static Object constantOf(PatternExpression literal) {
        return ((PatternConstant) ((PatternComparison) literal).getRight()).getValue();
    }

    private static List<String> namesOf(PatternAtom atom) {
        return atom.getArguments().stream()
                .map(argument -> {
                    return argument.getVariable().getName();
                })
                .toList();
    }
}
