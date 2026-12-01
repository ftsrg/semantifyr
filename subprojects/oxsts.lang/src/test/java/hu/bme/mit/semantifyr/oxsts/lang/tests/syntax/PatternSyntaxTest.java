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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternCount;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternEquality;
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
            }

            pred branch(Node node, other) <->
                next(node, other),
                !Node::next+(other, node),
                node != other
            ;
                next(node, other),
                node == other,
                count { next(node, _) } >= 2.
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
        assertThat(((PatternEquality) pattern.getBodies().get(0).getLiterals().get(2)).isNegated())
                .isTrue();
        var count = (PatternCount) pattern.getBodies().get(1).getLiterals().get(2);
        assertThat(count.getOp()).isEqualTo(ComparisonOp.GREATER_EQ);
        assertThat(count.getBound()).isEqualTo(2);
        assertThat(count.getAtom().getArguments().get(1).getVariable()).isEqualTo("_");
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
                refers error: bool = false
                refers pred: Counter[0..1]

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
