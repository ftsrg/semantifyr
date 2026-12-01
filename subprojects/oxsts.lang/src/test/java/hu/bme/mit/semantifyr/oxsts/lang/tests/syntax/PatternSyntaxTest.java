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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternFunctionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PatternSyntaxTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void everyLiteralParses() {
        var parsedPackage = parseHelper.parse("""
            package test

            class Node {
                refers next: Node[0..*]
                refers weight: int = 1
            }

            pred branch(Node node, other) <->
                next(node, other),
                !Node::next+(other, node),
                node != other
            ;
                next(node, other),
                node == other,
                count { next(node, _) } >= weight(node) * 2 - 1,
                max { next(node, target) -> weight(target) } > (weight(node) + 1) / 2.
            """);

        parsedPackage.assertNoResourceErrors();
        var pattern = (PatternDeclaration)
                parsedPackage.getOxstsPackage().getDeclarations().get(1);
        assertThat(pattern.isError()).isFalse();
        assertThat(pattern.getParameters().get(0).getTypeSpecification()).isNotNull();
        assertThat(pattern.getParameters().get(1).getTypeSpecification()).isNull();
        assertThat(pattern.getBodies()).hasSize(2);
        var closure = (PatternAtom) pattern.getBodies().get(0).getLiterals().get(1);
        assertThat(closure.isNegated()).isTrue();
        assertThat(closure.isTransitiveClosure()).isTrue();
        var inequality =
                (PatternComparison) pattern.getBodies().get(0).getLiterals().get(2);
        assertThat(inequality.getOp()).isEqualTo(ComparisonOp.NOT_EQ);
        assertThat(inequality.getLeft()).isInstanceOf(PatternVariable.class);
        var countComparison =
                (PatternComparison) pattern.getBodies().get(1).getLiterals().get(2);
        var count = (PatternAggregation) countComparison.getLeft();
        assertThat(count.getAggregator()).isEqualTo(PatternAggregator.COUNT);
        assertThat(count.getAtom().getArguments().get(1).getVariable()).isEqualTo("_");
        var difference = (PatternArithmetic) countComparison.getRight();
        assertThat(difference.getOp()).isEqualTo(ArithmeticOp.SUB);
        assertThat(((PatternArithmetic) difference.getLeft()).getOp()).isEqualTo(ArithmeticOp.MUL);
        var maximum = (PatternAggregation)
                ((PatternComparison) pattern.getBodies().get(1).getLiterals().get(3)).getLeft();
        assertThat(maximum.getAggregator()).isEqualTo(PatternAggregator.MAX);
        assertThat(maximum.getValue()).isInstanceOf(PatternAtom.class);
    }

    @Test
    void closureOfASymbolIsNoAddition() {
        var parsedPackage = parseHelper.parse("""
            package test

            class Node {
                refers next: Node[0..*]
            }

            pred reaches(Node node, Node other) <->
                next+(node, other).
            """);

        parsedPackage.assertNoResourceErrors();
        var pattern = (PatternDeclaration)
                parsedPackage.getOxstsPackage().getDeclarations().get(1);
        assertThat(((PatternAtom) pattern.getBodies().getFirst().getLiterals().getFirst()).isTransitiveClosure())
                .isTrue();
    }

    @Test
    void functionParsesAsOneExpressionAndAsCases() {
        var parsedPackage = parseHelper.parse("""
            package test

            class Node {
                refers weight: int = 0
            }

            int doubled(Node node) = weight(node) * 2.

            int classified(Node node) =
                weight(node) > 2 -> 1
            ;
                weight(node) <= 2 -> 0.
            """);

        parsedPackage.assertNoResourceErrors();
        var declarations = parsedPackage.getOxstsPackage().getDeclarations();
        var doubled = (PatternFunctionDeclaration) declarations.get(1);
        assertThat(doubled.getCases()).hasSize(1);
        assertThat(doubled.getCases().getFirst().getValue()).isNull();
        assertThat(doubled.getCases().getFirst().getCondition().getLiterals().getFirst())
                .isInstanceOf(PatternArithmetic.class);
        var classified = (PatternFunctionDeclaration) declarations.get(2);
        assertThat(classified.getCases()).hasSize(2);
        assertThat(classified.getCases()).allSatisfy(patternCase -> {
            assertThat(patternCase.getValue()).isInstanceOf(PatternConstant.class);
        });
    }

    @Test
    void errorPredicateMayLeaveOutPred() {
        var parsedPackage = parseHelper.parse("""
            package test

            class Node

            error pred orphan(Node node) <->
                Node(node).

            error lonely(Node node) <->
                Node(node).
            """);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getOxstsPackage().getDeclarations())
                .filteredOn(PatternDeclaration.class::isInstance)
                .allSatisfy(declaration -> {
                    assertThat(((PatternDeclaration) declaration).isError()).isTrue();
                });
    }

    @Test
    void patternKeywordsStayIdentifiers() {
        var parsedPackage = parseHelper.parse("""
            package test

            class Counter {
                var count: int := 0
                var sum: int := 0
                refers error: bool = false
                refers pred: Counter[0..1]
                refers min: int = 0
                refers max: int = 1

                redefine tran {
                    count := count + 1
                }
            }
            """);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.classByName("Counter").featureByName("pred").name())
                .isEqualTo("pred");
    }
}
