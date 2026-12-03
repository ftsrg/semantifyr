/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsValidator;
import hu.bme.mit.semantifyr.oxsts.lang.validation.PatternValidator;
import org.eclipse.xtext.diagnostics.Diagnostic;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PatternValidationTest {

    private static final String GRAPH = """
            package test

            enum Color {
                Red,
                Green,
            }

            class Node {
                refers next: Node[0..*]
                refers weight: int = 1
                refers ratio: real = 0.5
                refers active: bool = true
                refers color: Color = Color::Red
                refers anything: any = 1
                var visits: int := 0
            }

            class Graph {
                contains nodes: Node[0..*]
            }
            """;

    private static final int FIRST_LINE = 22;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void patternsFollowingTheRulesHaveNoIssue() {
        var parsedPackage = validate("""
                pred linked(first: Node, second: Node) {
                    next(first, second)
                } or {
                    next(second, first)
                }

                pred heavy(node: Node, limit: int) {
                    weight(node, limit)
                    limit > 2
                } or {
                    Node(node)
                    limit == weight(node) * 2
                    !active(node)
                }

                error pred unreachable(graph: Graph, node: Node) {
                    nodes(graph, node)
                    nodes(graph, root)
                    root != node
                    !next+(root, node)
                    count { next(node, _) } < 1
                    ratio(node) * 2 >= weight(node)
                    color(node) == Color::Green
                    anything(node) > 1.5
                    weight(node) != nothing
                }
                """);

        parsedPackage.assertNoValidationErrors();
        assertThat(parsedPackage.getIssues()).isEmpty();
    }

    @Test
    void aDataParameterABlockDoesNotBindIsAnInputEveryCallGivesAndNoErrorPredicateTakes() {
        var parsedPackage = validate("""
                pred above(node: Node, limit: int) {
                    weight(node) > limit
                }

                pred heavy(node: Node) {
                    weight(node, value)
                    above(node, value)
                }

                pred unbound(node: Node) {
                    Node(node)
                    above(node, limit)
                }

                error pred loose(node: Node, limit: int) {
                    weight(node) > limit
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@" + line(12),
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@" + line(15));
    }

    @Test
    void variableOfANegativeCallUsedElsewhereMustBeBoundPositively() {
        var parsedPackage = validate("""
                pred strange(node: Node) {
                    Node(node)
                    !next(node, other)
                    other != node
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@" + line(3),
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@" + line(4));
    }

    @Test
    void aLiteralStartingWithAParenthesisAfterABareNameIsRefused() {
        var parsedPackage = validate("""
                pred grouped(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) > limit
                    (limit + 1) > 2
                }

                pred calm(node: Node, limit: int) {
                    weight(node, limit)
                    (limit + 1) > 2
                }
                """);

        assertOnlyErrorsAre(parsedPackage, PatternValidator.LITERAL_READS_AS_CALL + "@" + line(4));
    }

    @Test
    void variableUsedOnceIsAWarningUnlessItStartsWithAnUnderscore() {
        var parsedPackage = validate("""
                pred hasNext(node: Node) {
                    next(node, other)
                }

                pred hasNextAgain(node: Node) {
                    next(node, _other)
                }
                """);

        parsedPackage.assertNoValidationErrors();
        parsedPackage.assertHasValidationIssue(PatternValidator.SINGLETON_PATTERN_VARIABLE, "'other'");
        assertThat(parsedPackage.getIssues()).hasSize(1);
    }

    @Test
    void recursionOutsideATransitiveClosureIsAnError() {
        var parsedPackage = validate("""
                pred reaches(source: Node, target: Node) {
                    next(source, target)
                } or {
                    next(source, middle)
                    reaches(middle, target)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, PatternValidator.RECURSIVE_PATTERN + "@" + line(5));
    }

    @Test
    void symbolCalledWithTheWrongNumberOfArgumentsIsAnError() {
        var parsedPackage = validate("""
                pred wrong(node: Node) {
                    next(node)
                    Node(node, node)
                    weight(node, _, _) > 1
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.PATTERN_ARITY_MISMATCH + "@" + line(2),
                PatternValidator.PATTERN_ARITY_MISMATCH + "@" + line(3),
                PatternValidator.PATTERN_ARITY_MISMATCH + "@" + line(4));
    }

    @Test
    void readingAVariableAPropertyOrATransitionIsAnIncorrectModality() {
        var parsedPackage = validate("""
                class Walker {
                    var steps: int := 0

                    prop moving(): bool {
                        return steps > 0
                    }

                    tran walk() {
                        steps := steps + 1
                    }
                }

                pred visited(node: Node) {
                    visits(node) > 0
                }

                pred moved(walker: Walker) {
                    Walker::moving(walker)
                }

                pred walked(walker: Walker) {
                    Walker::walk(walker)
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsValidator.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(14),
                OxstsValidator.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(18),
                OxstsValidator.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(22));
    }

    @Test
    void aDataVariableTakesItsFeaturesTypeAndKeepsIt() {
        var parsedPackage = validate("""
                pred mixed(node: Node) {
                    weight(node, value)
                    ratio(node, value)
                }

                pred mismatched(node: Node) {
                    color(node, value)
                    value > 1
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.INVALID_PATTERN_TERM + "@" + line(3),
                PatternValidator.INVALID_PATTERN_TERM + "@" + line(8));
    }

    @Test
    void anInstanceUsedAsAValueAndNothingOutsideAnAbsenceTestAreRefused() {
        var parsedPackage = validate("""
                pred strange(node: Node) {
                    next(node, other)
                    other > 1
                    Node(_)
                    count { next(node, _) } == nothing
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.INVALID_PATTERN_TERM + "@" + line(3),
                PatternValidator.INVALID_PATTERN_TERM + "@" + line(5));
    }

    @Test
    void aParameterOfAnyTypeAndAnAggregationOfAnAnyTypedFeatureAreRefused() {
        var parsedPackage = validate("""
                pred loose(node: Node, value: any) {
                    anything(node, value)
                }

                pred total(graph: Graph) {
                    sum { nodes(graph, node) -> anything(node) } > 1
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.INVALID_PATTERN_SYMBOL + "@" + line(1),
                PatternValidator.INVALID_PATTERN_TERM + "@" + line(6));
    }

    @Test
    void classErrorPredicatesAndDerivedFeaturesNameTheirHolderSelf() {
        var parsedPackage = validate("""
                class Hub : Graph {
                    derived refers heavyNodes: Node[0..*] {
                        nodes(self, heavyNodes)
                        weight(heavyNodes) > 1
                    }

                    error pred tooHeavy(limit: int) {
                        weight(heavy, limit)
                        heavyNodes(self, heavy)
                        limit > 3
                    }
                }

                pred outside(node: Node) {
                    next(self, node)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, PatternValidator.UNBOUND_PATTERN_VARIABLE + "@" + line(15));
    }

    @Test
    void aPatternDerivesADerivedFeatureOfInstancesWithoutSubsettingOrAnOpposite() {
        var parsedPackage = validate("""
                class Hub : Graph {
                    refers firstNodes: Node[0..*] {
                        nodes(self, firstNodes)
                    }

                    derived refers weights: int[0..*] {
                        nodes(self, node)
                        weight(node, weights)
                    }

                    derived refers subset: Node[0..*] subsets nodes {
                        nodes(self, subset)
                    }
                }

                class Peer {
                    refers next: Peer[0..*] opposite previous
                    derived refers previous: Peer[0..*] opposite next {
                        next(previous, self)
                    }
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.INVALID_DERIVED_FEATURE + "@" + line(2),
                PatternValidator.INVALID_DERIVED_FEATURE + "@" + line(6),
                PatternValidator.INVALID_DERIVED_FEATURE + "@" + line(11),
                PatternValidator.INVALID_DERIVED_FEATURE + "@" + line(18));
    }

    @Test
    void aPatternCallIsACompileTimeBooleanOverCompileTimeArguments() {
        var parsedPackage = validate("""
                pred heavier(node: Node, limit: int) {
                    weight(node, limit)
                    limit > 1
                }

                class Walker {
                    contains node: Node
                    var limit: int := 0

                    redefine tran {
                        inline if (heavier(node, 2)) {
                            assume(heavier(node, limit))
                        }
                    }
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsValidator.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(12));
    }

    @Test
    void anUnresolvedArgumentOfAPatternCallIsLeftToTheLinker() {
        var parsedPackage = parseHelper.parse(GRAPH + "\n" + """
                pred heavier(node: Node, limit: int) {
                    weight(node, limit)
                    limit > 1
                }

                class Walker {
                    contains node: Node

                    redefine tran {
                        assume(heavier(node, missing))
                    }
                }
                """, CheckMode.ALL);

        assertOnlyErrorsAre(parsedPackage, Diagnostic.LINKING_DIAGNOSTIC + "@" + line(10));
    }

    @Test
    void aMultiplicityReadsNoDerivedFeatureAndCallsNoPattern() {
        var parsedPackage = validate("""
                pred big(graph: Graph) {
                    count { nodes(graph, _) } > 1
                }

                class Hub : Graph {
                    derived refers heavyNodes: Node[0..*] {
                        nodes(self, heavyNodes)
                        weight(heavyNodes) > 1
                    }

                    var slots: int[if big(self) then 1 else 2] := [0, ...]
                    var marks: int[if heavyNodes == nothing then 1 else 2] := [0, ...]
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.READ_BEFORE_PATTERNS + "@" + line(11),
                PatternValidator.READ_BEFORE_PATTERNS + "@" + line(12));
    }

    @Test
    void callingAClassErrorPredicateAndNamingAPatternWithoutCallingItAreRefused() {
        var parsedPackage = validate("""
                pred heavy(node: Node) {
                    weight(node) > 1
                }

                class Hub : Graph {
                    var flagged: bool := false

                    error pred crowded() {
                        count { nodes(self, _) } > 3
                    }

                    redefine tran {
                        inline if (crowded()) {
                            flagged := true
                        }
                        flagged := heavy
                    }
                }

                pred callsInvariant(hub: Hub) {
                    Hub::crowded(hub)
                }
                """);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> issue.getSeverity() == Severity.ERROR)
                .extracting(issue -> issue.getCode() + "@" + issue.getLineNumber())
                .contains(
                        OxstsValidator.INCORRECT_CALLED_ELEMENT + "@" + line(13),
                        OxstsValidator.INCORRECT_CALLED_ELEMENT + "@" + line(16),
                        PatternValidator.INVALID_PATTERN_SYMBOL + "@" + line(21));
    }

    @Test
    void aFeatureDerivedByAPatternNeitherRedefinesNorIsRedefined() {
        var parsedPackage = validate("""
                class Hub : Graph {
                    derived refers heavyNodes: Node[0..*] {
                        nodes(self, heavyNodes)
                        weight(heavyNodes) > 1
                    }
                }

                class Rehub : Hub {
                    redefine refers heavyNodes: Node[0..*]
                    redefine derived refers nodes: Node[0..*] {
                        Node(nodes)
                    }
                }

                class Holder {
                    contains hub: Hub {
                        redefine refers heavyNodes: Node[0..*]
                    }
                }

                class Renamer : Hub {
                    refers lightNodes: Node[0..*] redefines heavyNodes
                }
                """);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> issue.getSeverity() == Severity.ERROR)
                .extracting(issue -> issue.getCode() + "@" + issue.getLineNumber())
                .contains(
                        OxstsValidator.UNSUPPORTED_FEATURE + "@" + line(9),
                        OxstsValidator.UNSUPPORTED_FEATURE + "@" + line(10),
                        OxstsValidator.UNSUPPORTED_FEATURE + "@" + line(17),
                        OxstsValidator.UNSUPPORTED_FEATURE + "@" + line(22));
    }

    private static int line(int lineOfPatterns) {
        return FIRST_LINE + lineOfPatterns - 1;
    }

    private WrappedOxstsPackage validate(String patterns) {
        var parsedPackage = parseHelper.parse(GRAPH + "\n" + patterns, CheckMode.ALL);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage;
    }

    private void assertOnlyErrorsAre(WrappedOxstsPackage parsedPackage, String... codesAtLines) {
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(codesAtLines);
    }
}
