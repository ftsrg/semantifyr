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
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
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
    void patternsFollowingTheRulesPass() {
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

        parsedPackage.assertNoValidationIssues();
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
                OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(12),
                OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(15));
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
                OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(3),
                OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(4));
    }

    @Test
    void anEqualityChecksADataVariableAndBindsNone() {
        var parsedPackage = validate("""
                pred doubled(node: Node) {
                    weight(node, value)
                    result == value * 2
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(3));
    }

    @Test
    void aLiteralStartingWithAParenthesisAfterABareNameIsRejected() {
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

                pred separated(node: Node, limit: int) {
                    weight(node, limit)
                    weight(node) > limit;
                    (limit + 1) > 2
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.LITERAL_READS_AS_CALL + "@" + line(4));
    }

    @Test
    void aVariableNamedAsAGlobalIsWarnedAboutAsANewVariable() {
        var parsedPackage = validate("""
                global containment root: Node

                pred rooted(node: Node) {
                    next(node, root)
                    Node(root)
                }

                pred fromRoot(node: Node) {
                    root(start)
                    next(start, node)
                }
                """);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.VARIABLE_NAMED_AS_GLOBAL.equals(issue.getCode());
                })
                .extracting(issue -> {
                    return issue.getSeverity() + "@" + issue.getLineNumber() + " " + issue.getMessage();
                })
                .containsExactly(Severity.WARNING + "@" + line(4)
                        + " 'root' is a new variable, not the global 'root', which a pattern reads as 'root(a)'.");
    }

    @Test
    void variableUsedOnceIsWarnedUnlessItStartsWithAnUnderscore() {
        var parsedPackage = validate("""
                pred hasNext(node: Node) {
                    next(node, other)
                }

                pred hasNextAgain(node: Node) {
                    next(node, _other)
                }
                """);

        assertThat(parsedPackage.getIssues())
                .extracting(issue -> {
                    return issue.getSeverity() + " " + issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactly(Severity.WARNING + " " + OxstsIssueCodes.SINGLETON_PATTERN_VARIABLE + "@" + line(2));
    }

    @Test
    void aNameUsedOnlyInTwoNegatedCallsIsAVariableOfEachAndWarnedAboutInBoth() {
        var parsedPackage = validate("""
                pred isolated(source: Node) {
                    Node(source)
                    !next(source, other)
                    !next(other, source)
                }
                """);

        assertThat(parsedPackage.getIssues())
                .extracting(issue -> {
                    return issue.getSeverity() + " " + issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactly(
                        Severity.WARNING + " " + OxstsIssueCodes.SINGLETON_PATTERN_VARIABLE + "@" + line(3),
                        Severity.WARNING + " " + OxstsIssueCodes.SINGLETON_PATTERN_VARIABLE + "@" + line(4));
    }

    @Test
    void recursionOutsideATransitiveClosureIsRejected() {
        var parsedPackage = validate("""
                pred reaches(source: Node, target: Node) {
                    next(source, target)
                } or {
                    next(source, middle)
                    reaches(middle, target)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.RECURSIVE_PATTERN + "@" + line(5));
    }

    @Test
    void aDerivedFeatureRecursionOutsideATransitiveClosureIsRejected() {
        var parsedPackage = validate("""
                class Holder {
                    derived refers active: Node[0..*] {
                        reachable(self, active)
                    }
                }

                pred reachable(source: Holder, target: Node) {
                    Holder::active(source, target)
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.RECURSIVE_PATTERN + "@" + line(3),
                OxstsIssueCodes.RECURSIVE_PATTERN + "@" + line(8));
    }

    @Test
    void symbolCalledWithTheWrongNumberOfArgumentsIsRejected() {
        var parsedPackage = validate("""
                pred wrong(node: Node) {
                    next(node)
                    Node(node, node)
                    weight(node, _, _) > 1
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.PATTERN_ARITY_MISMATCH + "@" + line(2),
                OxstsIssueCodes.PATTERN_ARITY_MISMATCH + "@" + line(3),
                OxstsIssueCodes.PATTERN_ARITY_MISMATCH + "@" + line(4));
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
                OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(14),
                OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(18),
                OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(22));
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
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(3),
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(8));
    }

    @Test
    void anInstanceUsedAsAValueAndNothingOutsideAnAbsenceTestAreRejected() {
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
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(3),
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(5));
    }

    @Test
    void anInstanceComparedWithAValueVariableIsRejected() {
        var parsedPackage = validate("""
                pred equalToData(node: Node) {
                    weight(node, value)
                    node == value
                }

                pred orderedAgainstData(node: Node) {
                    ratio(node, value)
                    value < node
                }

                pred differentFromAny(node: Node) {
                    anything(node, value)
                    value != node
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(3),
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(8),
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(13));
    }

    @Test
    void aParameterOfAnyTypeIsRejected() {
        var parsedPackage = validate("""
                pred loose(node: Node, value: any) {
                    anything(node, value)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_PARAMETER + "@" + line(1));
    }

    @Test
    void anAggregationReadsNoAnyTypedFeature() {
        var parsedPackage = validate("""
                pred total(graph: Graph) {
                    sum { nodes(graph, node) -> anything(node) } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void aPatternWithInputsIsNotAggregated() {
        var parsedPackage = validate("""
                pred heavy(node: Node) {
                    weight(node) > 1
                }

                pred above(node: Node, limit: int) {
                    weight(node) > limit
                }

                pred crowded(graph: Graph) {
                    nodes(graph, first)
                    weight(first, limit)
                    count { heavy(_) } > 1
                    count { above(_, limit) } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(13));
    }

    @Test
    void aBlockThatNoKindOfItsAnyValuesTypesIsRejected() {
        var parsedPackage = validate("""
                pred odd(node: Node) {
                    anything(node, value)
                    value > 1
                    value == "one"
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(1));
    }

    @Test
    void aBlockWithAnotherTypeProblemIsNotAlsoRejectedForItsAnyValues() {
        var parsedPackage = validate("""
                pred odd(node: Node) {
                    weight(node, value)
                    color(node, value)
                    anything(node, other)
                    other > 1
                    other == "one"
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(3));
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

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(15));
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
                OxstsIssueCodes.INVALID_DERIVED_FEATURE + "@" + line(2),
                OxstsIssueCodes.INVALID_DERIVED_FEATURE + "@" + line(6),
                OxstsIssueCodes.INVALID_DERIVED_FEATURE + "@" + line(11),
                OxstsIssueCodes.INVALID_DERIVED_FEATURE + "@" + line(18));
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

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(12));
    }

    @Test
    void aFeatureAPatternReadsHasNoBindingThatReadsAPatternDirectlyOrThroughAnotherFeature() {
        var parsedPackage = validate("""
                pred heavy(node: Node) {
                    weight(node) > 1
                }

                class Marked : Node {
                    refers flagged: bool = heavy(self)
                    refers echoed: bool = flagged
                }

                error pred flaggedNode(node: Marked) {
                    flagged(node)
                }

                error pred echoedNode(node: Marked) {
                    echoed(node)
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(11),
                OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(15));
    }

    @Test
    void noSubsetterOfAFeatureAPatternReadsHasABindingThatReadsAPattern() {
        var parsedPackage = validate("""
                class Holder {
                    contains items: Node[0..*]
                    derived refers active: Node[0..*] {
                        items(self, active)
                    }
                    refers chosen: Node[0..*]
                    refers picked: Node[0..*] subsets chosen = active
                    refers listed: Node[0..*]
                    refers middle: Node[0..*] subsets listed
                    refers deep: Node[0..*] subsets middle = active
                    refers kept: Node[0..*]
                    refers copied: Node[0..*] subsets kept = items
                    refers plain: Node[0..*]
                    refers mirrored: Node[0..*] subsets plain = items
                }

                class Special : Holder {
                    redefine refers copied: Node[0..*] = active
                }

                error pred chosenTwice(holder: Holder) {
                    count { chosen(holder, _) } > 1
                }

                error pred listedTwice(holder: Holder) {
                    count { listed(holder, _) } > 1
                }

                error pred keptTwice(holder: Holder) {
                    count { kept(holder, _) } > 1
                }

                error pred plainTwice(holder: Holder) {
                    count { plain(holder, _) } > 1
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(22),
                OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(26),
                OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(30));
    }

    @Test
    void aFeatureAPatternReadsIsNotBoundToAFeatureWhoseSubsetterReadsAPattern() {
        var parsedPackage = validate("""
                class Holder {
                    contains items: Node[0..*]
                    derived refers active: Node[0..*] {
                        items(self, active)
                    }
                    refers chosen: Node[0..*] = picked
                    refers picked: Node[0..*]
                    refers narrowed: Node[0..*] subsets picked = active
                }

                error pred chosenTwice(holder: Holder) {
                    count { chosen(holder, _) } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(12));
    }

    @Test
    void aDerivedFeatureAPatternReadsIsNotTheOppositeOfAFeatureBoundByAPattern() {
        var parsedPackage = validate("""
                class Peer {
                    contains children: Peer[0..*]
                    derived refers active: Peer[0..*] {
                        children(self, active)
                    }
                    refers next: Peer[0..*] opposite previous = active
                    derived refers previous: Peer[0..*] opposite next
                }

                error pred followed(peer: Peer) {
                    previous(peer, _)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(11));
    }

    @Test
    void aFeatureTypesNoPatternParameter() {
        var parsedPackage = validate("""
                class Hub {
                    contains members: Node[0..*]

                    error pred heavyMember(member: members) {
                        weight(member) > 1
                    }
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_PARAMETER + "@" + line(4));
    }

    @Test
    void aRuntimeTransitionParameterIsNoArgumentOfAPatternCall() {
        var parsedPackage = validate("""
                pred heavier(node: Node, limit: int) {
                    weight(node, limit)
                    limit > 1
                }

                class Walker {
                    contains node: Node

                    tran step(limit: int) {
                        assume(heavier(node, limit))
                    }
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH + "@" + line(10));
    }

    @Test
    void aStaticTransitionParameterIsAnArgumentOfAPatternCall() {
        var parsedPackage = validate("""
                pred heavier(node: Node, limit: int) {
                    weight(node, limit)
                    limit > 1
                }

                class Walker {
                    contains node: Node

                    tran step(static limit: int) {
                        assume(heavier(node, limit))
                    }
                }
                """);

        parsedPackage.assertNoValidationErrors();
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
    void aContainmentMultiplicityReadsNoDerivedFeatureAndCallsNoPattern() {
        var parsedPackage = validate("""
                pred big(graph: Graph) {
                    count { nodes(graph, _) } > 1
                }

                class Hub : Graph {
                    derived refers heavyNodes: Node[0..*] {
                        nodes(self, heavyNodes)
                        weight(heavyNodes) > 1
                    }

                    contains spares: Node[if big(self) then 1 else 2]
                    contains extras: Node[if heavyNodes == nothing then 1 else 2]
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(11),
                OxstsIssueCodes.READ_BEFORE_PATTERNS + "@" + line(12));
    }

    @Test
    void aWarningPredicateTakesNoInputAndIsNotCalledInAClass() {
        var parsedPackage = validate("""
                warning pred loose(node: Node, limit: int) "A node is heavy" {
                    weight(node) > limit
                }

                class Hub : Graph {
                    warning pred crowded() "A hub is crowded" {
                        count { nodes(self, _) } > 3
                    }
                }

                pred callsInvariant(hub: Hub) {
                    Hub::crowded(hub)
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(1),
                OxstsIssueCodes.INVALID_PATTERN_SYMBOL + "@" + line(12));
    }

    @Test
    void onlyAnErrorOrAWarningPredicateHasAMessage() {
        var parsedPackage = validate("""
                pred silent(node: Node) "A node is heavy" {
                    weight(node) > 1
                }

                error pred light(node: Node) "A node weighs nothing" {
                    weight(node) < 1
                }

                warning pred heavy(node: Node) "A node is heavy" {
                    weight(node) > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.UNREPORTED_PATTERN_MESSAGE + "@" + line(1));
    }

    @Test
    void aClassErrorPredicateIsEvaluatedNotCalled() {
        var parsedPackage = validate("""
                class Hub : Graph {
                    var flagged: bool := false

                    error pred crowded() {
                        count { nodes(self, _) } > 3
                    }

                    redefine tran {
                        inline if (crowded()) {
                            flagged := true
                        }
                    }
                }

                pred callsInvariant(hub: Hub) {
                    Hub::crowded(hub)
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.INCORRECT_CALLED_ELEMENT + "@" + line(9),
                OxstsIssueCodes.INVALID_PATTERN_SYMBOL + "@" + line(16));
    }

    @Test
    void aClassErrorPredicateReachedThroughANavigationIsRejected() {
        var parsedPackage = validate("""
                class Hub : Graph {
                    error pred crowded() {
                        count { nodes(self, _) } > 3
                    }
                }

                class Host {
                    contains hub: Hub
                    var flagged: bool := false

                    redefine tran {
                        flagged := hub.crowded
                        inline if (hub.crowded()) {
                            flagged := true
                        }
                    }
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.INCORRECT_CALLED_ELEMENT + "@" + line(12),
                OxstsIssueCodes.INCORRECT_CALLED_ELEMENT + "@" + line(13));
    }

    @Test
    void aPatternNamedWithoutItsArgumentsIsRejected() {
        var parsedPackage = validate("""
                pred heavy(node: Node) {
                    weight(node) > 1
                }

                class Hub : Graph {
                    var flagged: bool := false

                    redefine tran {
                        flagged := heavy
                    }
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INCORRECT_CALLED_ELEMENT + "@" + line(9));
    }

    @Test
    void aFeatureDerivedByAPatternIsNotRedefined() {
        var parsedPackage = validate("""
                class Hub : Graph {
                    derived refers heavyNodes: Node[0..*] {
                        nodes(self, heavyNodes)
                        weight(heavyNodes) > 1
                    }
                }

                class Rehub : Hub {
                    redefine refers heavyNodes: Node[0..*]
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

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.UNSUPPORTED_FEATURE + "@" + line(9),
                OxstsIssueCodes.UNSUPPORTED_FEATURE + "@" + line(14),
                OxstsIssueCodes.UNSUPPORTED_FEATURE + "@" + line(19));
    }

    @Test
    void aFeatureDerivedByAPatternRedefinesNoOther() {
        var parsedPackage = validate("""
                class Rehub : Graph {
                    redefine derived refers nodes: Node[0..*] {
                        Node(nodes)
                    }
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.UNSUPPORTED_FEATURE + "@" + line(2));
    }

    @Test
    void aTermReadingAFeatureOfInstancesIsRejected() {
        var parsedPackage = validate("""
                pred followsItself(node: Node) {
                    next(node) == node
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void aNegatedTermIsRejected() {
        var parsedPackage = validate("""
                pred light(node: Node) {
                    !weight(node) > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void aCallOfAnEnumerationIsRejected() {
        var parsedPackage = validate("""
                pred colored(node: Node) {
                    Color(node)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_SYMBOL + "@" + line(2));
    }

    @Test
    void aClosureOfARelationToAValueIsRejected() {
        var parsedPackage = validate("""
                pred weighed(node: Node) {
                    weight+(node, _)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.PATTERN_ARITY_MISMATCH + "@" + line(2));
    }

    @Test
    void aNegatedCallInAnAggregationIsRejected() {
        var parsedPackage = validate("""
                pred isolated(node: Node) {
                    count { !next(node, _) } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void anUnderscoreParameterIsRejected() {
        var parsedPackage = validate("""
                pred anyNode(_: Node) {
                    Node(_)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_PARAMETER + "@" + line(1));
    }

    @Test
    void aLiteralThatIsNeitherACallNorAComparisonIsRejected() {
        var parsedPackage = validate("""
                pred heavier(node: Node) {
                    weight(node) + 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void aBareNameAsALiteralIsRejectedOnlyAsALiteral() {
        var parsedPackage = validate("""
                pred named(node: Node) {
                    Node(node)
                    other
                }
                """);

        assertThat(parsedPackage.getIssues())
                .extracting(issue -> {
                    return issue.getSeverity() + " " + issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactly(Severity.ERROR + " " + OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(3));
    }

    @Test
    void anEmptyBlockIsRejected() {
        var parsedPackage = validate("""
                pred empty(node: Node) {
                } or {
                    Node(node)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(1));
        parsedPackage.assertHasValidationIssue(
                OxstsIssueCodes.INVALID_PATTERN_TERM, "A block holds at least one literal.");
    }

    @Test
    void aComparisonInsideATermIsRejected() {
        var parsedPackage = validate("""
                pred consistent(node: Node) {
                    (weight(node) > 1) == active(node)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void instancesOrderedByLessThanAreRejected() {
        var parsedPackage = validate("""
                pred before(node: Node) {
                    next(node, other)
                    node < other
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(3));
    }

    @Test
    void nothingInArithmeticIsRejected() {
        var parsedPackage = validate("""
                pred heavy(node: Node) {
                    weight(node) + nothing > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void arithmeticOverAValueOfAnEnumerationIsRejected() {
        var parsedPackage = validate("""
                pred doubled(node: Node) {
                    color(node) * 2 > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void aSignOverABoolIsRejected() {
        var parsedPackage = validate("""
                pred negative(node: Node) {
                    0 < -active(node)
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void anUnderscoreIsNoValueButComparesWithAnInstance() {
        var parsedPackage = validate("""
                pred bounded(node: Node) {
                    weight(node) > _
                }

                pred shifted(node: Node) {
                    weight(node) + _ > 3
                }

                pred signed(node: Node) {
                    0 < -_
                }

                pred same(node: Node) {
                    weight(node, value)
                    _ == value
                }

                pred linked(node: Node) {
                    Node(node)
                    node == _
                }
                """);

        assertOnlyErrorsAre(
                parsedPackage,
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2),
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(6),
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(10),
                OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(15));
    }

    @Test
    void aCountWithAValueIsRejected() {
        var parsedPackage = validate("""
                pred crowded(node: Node) {
                    count { next(node, other) -> weight(other) } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void aSumWithoutAValueIsRejected() {
        var parsedPackage = validate("""
                pred crowded(node: Node) {
                    sum { next(node, _) } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void aSumOfValuesOfAnEnumerationIsRejected() {
        var parsedPackage = validate("""
                pred colorful(node: Node) {
                    sum { next(node, other) -> color(other) } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.INVALID_PATTERN_TERM + "@" + line(2));
    }

    @Test
    void anAggregatedValueReadingAVariableOfNoAggregatedCallIsRejected() {
        var parsedPackage = validate("""
                pred heavy(node: Node) {
                    weight(node, limit)
                    sum { next(node, _) -> limit } > 1
                }
                """);

        assertOnlyErrorsAre(parsedPackage, OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE + "@" + line(3));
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
