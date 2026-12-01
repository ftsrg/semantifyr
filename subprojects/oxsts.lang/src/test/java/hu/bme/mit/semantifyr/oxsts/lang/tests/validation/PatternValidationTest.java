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
import hu.bme.mit.semantifyr.oxsts.lang.validation.PatternValidator;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PatternValidationTest {

    private static final String GRAPH = """
            package test

            class Node {
                refers next: Node[0..*]
                refers weight: int = 0
                refers active: bool = true
            }

            class Graph {
                contains nodes: Node[0..*]
            }

            global containment graph: Graph[1]

            global reference limit: int = 3

            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void patternFollowingTheRulesHasNoIssue() {
        var parsedPackage = validate("""
            pred edge(source, target) <->
                Node(source),
                next(source, target).

            error pred unreachable(Graph graph, Node node) <->
                nodes(graph, node),
                nodes(graph, root),
                root != node,
                !edge+(root, node),
                !next(node, _),
                count { nodes(graph, _) } > 1.
            """);

        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void untypedParameterNotBoundPositivelyInAClauseIsAnError() {
        var parsedPackage = validate("""
            pred isolated(node) <->
                Node(node)
            ;
                !next(node, _).
            """);

        assertOnlyErrorsAre(parsedPackage, PatternValidator.UNBOUND_PATTERN_VARIABLE + "@20");
    }

    @Test
    void variableOfANegativeCallUsedElsewhereMustBeBoundPositively() {
        var parsedPackage = validate("""
            pred unlinked(Node node) <->
                !next(node, other),
                other != node.
            """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@18",
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@19");
    }

    @Test
    void variableUsedOnceIsAWarningUnlessItStartsWithAnUnderscore() {
        var parsedPackage = validate("""
            pred hasNext(Node node) <->
                next(node, other).

            pred hasNextToo(Node node) <->
                next(node, _other).
            """);

        assertThat(parsedPackage.getIssues())
                .extracting(issue -> {
                    return issue.getSeverity() + " " + issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactly("WARNING " + PatternValidator.SINGLETON_PATTERN_VARIABLE + "@18");
    }

    @Test
    void recursionOutsideATransitiveClosureIsAnError() {
        var parsedPackage = validate("""
            pred reaches(Node source, Node target) <->
                next(source, target)
            ;
                next(source, middle),
                reaches(middle, target).
            """);

        assertOnlyErrorsAre(parsedPackage, PatternValidator.RECURSIVE_PATTERN + "@21");
    }

    @Test
    void symbolCalledWithTheWrongNumberOfArgumentsIsAnError() {
        var parsedPackage = validate("""
            pred wrong(Node node) <->
                next(node),
                Node+(node, node).
            """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.PATTERN_ARITY_MISMATCH + "@18",
                PatternValidator.PATTERN_ARITY_MISMATCH + "@19");
    }

    @Test
    void dataTypeParameterValueCalledAsARelationAndNegatedAggregationAreRefused() {
        var parsedPackage = validate("""
            pred heavy(Node node, int weight) <->
                weight(node, weight),
                count { !next(node, _) } > 1.
            """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.INVALID_PATTERN_SYMBOL + "@17",
                PatternValidator.INVALID_PATTERN_TERM + "@18",
                PatternValidator.INVALID_PATTERN_TERM + "@19");
    }

    @Test
    void valuesFollowingTheRulesHaveNoIssue() {
        var parsedPackage = validate("""
            pred heavy(Node node) <->
                weight(node) * 2 > count { next(node, _) } + limit().

            pred heaviest(Graph graph, Node node) <->
                nodes(graph, node),
                active(node),
                weight(node) == max { nodes(graph, other) -> weight(other) }.

            error pred unusedGraph(Graph graph) <->
                graph(graph),
                !nodes(graph, _).
            """);

        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void variableAsAValueMismatchedValuesAndAnAggregationWithoutItsValueAreRefused() {
        var parsedPackage = validate("""
            pred wrong(Node node, Node other) <->
                next(node, other),
                weight(node) > other,
                active(node) < 1,
                sum { next(node, _) } > 0,
                max { next(node, _third) -> weight(_fourth) } > 0.
            """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.INVALID_PATTERN_TERM + "@19",
                PatternValidator.INVALID_PATTERN_TERM + "@20",
                PatternValidator.INVALID_PATTERN_TERM + "@21",
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@22");
    }

    @Test
    void functionsFollowingTheRulesHaveNoIssue() {
        var parsedPackage = validate("""
            int doubledWeight(Node node) = weight(node) * 2.

            int heaviestWeight(Graph graph) =
                nodes(graph, _) -> max { nodes(graph, node) -> weight(node) }.

            bool heavy(Node node) = weight(node) > 3.

            int rank(Node node) =
                active(node) -> 1
            ;
                !active(node) -> 0.

            pred heavyNode(Graph graph, Node node) <->
                nodes(graph, node),
                heavy(node),
                doubledWeight(node) + rank(node) < heaviestWeight(graph).
            """);

        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void caseOfTheWrongTypeWithoutValueOrReadingAnUnboundVariableAndRecursionAreRefused() {
        var parsedPackage = validate("""
            int wrongType(Node node) = active(node).

            int missingValue(Node node) =
                active(node)
            ;
                !active(node) -> 0.

            int unboundValue(Node node) =
                active(node) -> weight(other).

            int looping(Node node) = looping(node) + 1.
            """);

        assertOnlyErrorsAre(
                parsedPackage,
                PatternValidator.INVALID_PATTERN_TERM + "@17",
                PatternValidator.INVALID_PATTERN_TERM + "@20",
                PatternValidator.UNBOUND_PATTERN_VARIABLE + "@25",
                PatternValidator.RECURSIVE_PATTERN + "@27");
    }

    private WrappedOxstsPackage validate(String patterns) {
        var parsedPackage = parseHelper.parse(GRAPH + patterns, CheckMode.ALL);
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
