/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.formatting;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import com.google.inject.Provider;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import org.eclipse.xtext.formatting2.FormatterRequest;
import org.eclipse.xtext.formatting2.IFormatter2;
import org.eclipse.xtext.formatting2.regionaccess.TextRegionAccessBuilder;
import org.eclipse.xtext.resource.XtextResource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class ParsedTextFormatterTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private Provider<IFormatter2> formatter;

    @Inject
    private Provider<FormatterRequest> formatterRequest;

    @Inject
    private Provider<TextRegionAccessBuilder> regionAccessBuilder;

    @ParameterizedTest
    @ValueSource(strings = {"<", "<=", ">", ">=", "==", "!=", "+", "-", "*", "/", "&&", "||", "^^"})
    void binaryOperatorGetsOneSpaceOnEachSide(String operator) {
        assertFormatted("""
                package test

                class Node {
                    var x: int := 0

                    redefine prop {
                        return x%1$sx
                    }
                }
                """.formatted(operator), """
                package test

                class Node {
                    var x: int := 0

                    redefine prop {
                        return x %1$s x
                    }
                }
                """.formatted(operator));
    }

    @Test
    void declarationColonIsFollowedByOneSpace() {
        assertFormatted("""
                package test

                class Node {
                    contains nodes:Node[0..2]
                    var x:int := 0

                    tran step(amount:int) {
                        var y:int := amount
                    }

                    prop isPositive(value:int): bool {
                        return value > 0
                    }
                }
                """, """
                package test

                class Node {
                    contains nodes: Node[0..2]
                    var x: int := 0

                    tran step(amount: int) {
                        var y: int := amount
                    }

                    prop isPositive(value: int): bool {
                        return value > 0
                    }
                }
                """);
    }

    @Test
    void declarationColonAndParenthesesFollowTheNameDirectly() {
        assertFormatted("""
                package test

                annotation Marker (label : string)

                class Node {
                    var x : int := 0

                    tran step (amount : int) {
                        assume (x > 0)
                        havoc (x)
                        inline step (1)
                    }

                    prop isPositive (value : int) : bool {
                        return value > 0
                    }
                }

                @Marker ("node")
                class Marked {
                }
                """, """
                package test

                annotation Marker(label: string)

                class Node {
                    var x: int := 0

                    tran step(amount: int) {
                        assume(x > 0)
                        havoc(x)
                        inline step(1)
                    }

                    prop isPositive(value: int): bool {
                        return value > 0
                    }
                }

                @Marker("node")
                class Marked {
                }
                """);
    }

    @Test
    void literalsParenthesesAndReturnTypesAreWrittenCompactly() {
        assertFormatted("""
                package test

                enum Color { Red, Green ,Blue }

                class Node {
                    var values: int[3] := [1 ,2,  3]

                    prop first(): Node [ 0 .. 1 ] {
                        return nothing
                    }

                    redefine prop {
                        return AG ( !( values[0] > 0 ) )
                    }
                }
                """, """
                package test

                enum Color {
                    Red,
                    Green,
                    Blue
                }

                class Node {
                    var values: int[3] := [1, 2, 3]

                    prop first(): Node[0..1] {
                        return nothing
                    }

                    redefine prop {
                        return AG (!(values[0] > 0))
                    }
                }
                """);
    }

    @Test
    void sizeFromABindingAndARepeatedLastValueAreWrittenCompactly() {
        assertFormatted("""
                package test

                class Store {
                    refers capacity: int

                    var slots: int[ 0 .. capacity ] := [1 ,2 ,  ... ]
                }
                """, """
                package test

                class Store {
                    refers capacity: int

                    var slots: int[0..capacity] := [1, 2, ...]
                }
                """);
    }

    @Test
    void keywordsGetOneSpace() {
        assertFormatted("""
                package   test

                abstract   class Node {
                    contains   first:   Node[0..1]   subsets   nodes
                    contains   nodes:   Node[0..*]
                    abstract   tran   step()
                    abstract   tran   visit(static   other: Node)
                    redefine   tran {
                    }
                }
                """, """
                package test

                abstract class Node {
                    contains first: Node[0..1] subsets nodes
                    contains nodes: Node[0..*]
                    abstract tran step()
                    abstract tran visit(static other: Node)
                    redefine tran {
                    }
                }
                """);
    }

    @Test
    void elseIsSurroundedByOneSpace() {
        assertFormatted("""
                package test

                class Node {
                    var x: int := 0

                    redefine tran {
                        if (x < 3) {
                            x := x + 1
                        }else{
                            x := 0
                        }
                        inline if (true) {
                            x := 1
                        }else   {
                            x := 2
                        }
                    }
                }
                """, """
                package test

                class Node {
                    var x: int := 0

                    redefine tran {
                        if (x < 3) {
                            x := x + 1
                        } else {
                            x := 0
                        }
                        inline if (true) {
                            x := 1
                        } else {
                            x := 2
                        }
                    }
                }
                """);
    }

    @Test
    void blankLineSeparatesThePackageLineFromTheDeclarations() {
        assertFormatted("""
                package test
                class First {
                }
                class Second {
                }
                """, """
                package test

                class First {
                }
                class Second {
                }
                """);
    }

    @Test
    void fileWithoutAPackageLineStartsWithItsFirstDeclaration() {
        assertFormatted("""

                class First {
                }
                """, """
                class First {
                }
                """);
    }

    @Test
    void membersKeepAtMostOneBlankLine() {
        assertFormatted("""
                package test

                class Node {
                    var x: int := 0
                    var y: int := 0



                    var z: int := 0
                }
                """, """
                package test

                class Node {
                    var x: int := 0
                    var y: int := 0

                    var z: int := 0
                }
                """);
    }

    @Test
    void blocksAreIndentedConsistently() {
        assertFormatted("""
                package test

                class Node {
                var x: int := 0
                        redefine tran {
                  choice {
                x := 1
                      } or {
                            x := 2
                  }
                }
                }
                """, """
                package test

                class Node {
                    var x: int := 0
                    redefine tran {
                        choice {
                            x := 1
                        } or {
                            x := 2
                        }
                    }
                }
                """);
    }

    @Test
    void commentOnTheLastLineOfABlockKeepsTheBlockIndentation() {
        assertFormatted("""
                package test

                class Node {
                    redefine tran {
                        choice {
                            assume(true)
                        } or {
                            // nothing happens
                        }
                    }
                }
                """);
    }

    @Test
    void patternIsWrittenAsATransitionsBranches() {
        assertFormatted("""
                package test

                class Node {
                    refers next: Node[0..*]
                    refers weight: int = 0
                }

                error  pred   cycle( node : Node ,other:Node ){next ( node,other )   ! next + ( other , node ) }or{node!=other
                count{next(node,_)}>=2    weight(node)*2>max{next(node,other)->weight(other)}+(-1)}
                """, """
                package test

                class Node {
                    refers next: Node[0..*]
                    refers weight: int = 0
                }

                error pred cycle(node: Node, other: Node) {
                    next(node, other)
                    !next+(other, node)
                } or {
                    node != other
                    count { next(node, _) } >= 2
                    weight(node) * 2 > max { next(node, other) -> weight(other) } + (-1)
                }
                """);
    }

    @Test
    void messageOfAPredicateStandsBetweenItsParametersAndItsBlock() {
        assertFormatted("""
                package test

                class Node {
                    refers next: Node[0..*]
                    warning   pred  last( )"A  node is last"{next(self,_)}
                }

                error pred loop(node: Node)
                "A node follows itself"
                {next(node, node)}

                warning  pred   lonely( node : Node )   "A node is alone"   {!next(node,_)}or{node==node}
                """, """
                package test

                class Node {
                    refers next: Node[0..*]
                    warning pred last() "A  node is last" {
                        next(self, _)
                    }
                }

                error pred loop(node: Node) "A node follows itself" {
                    next(node, node)
                }

                warning pred lonely(node: Node) "A node is alone" {
                    !next(node, _)
                } or {
                    node == node
                }
                """);
    }

    @Test
    void formattedPatternStaysAsItIs() {
        assertFormatted("""
                package test

                class Node {
                    refers next: Node[0..*]
                    refers weight: int = 0
                }

                pred linked(source: Node, target: Node) {
                    next(source, target)
                }

                pred unlinked(source: Node, target: Node) {
                    !linked(source, target)
                    source == target
                } or {
                    Node::next+(target, source)
                    count { next(target, _) } - 1 > sum { next(source, other) -> weight(other) * 2 }
                }
                """);
    }

    @Test
    void aSemicolonStaysAfterItsLiteral() {
        assertFormatted("""
                package test

                class Node {
                    refers next: Node[0..*]
                }

                pred linked(source: Node, target: Node) {
                    next(source, target) ;  source != target;
                }
                """, """
                package test

                class Node {
                    refers next: Node[0..*]
                }

                pred linked(source: Node, target: Node) {
                    next(source, target);
                    source != target;
                }
                """);
    }

    @Test
    void aTrailingCommaOfAPatternSignatureAndOfACallStaysBeforeTheBracket() {
        assertFormatted("""
                package test

                class Node {
                    refers next: Node[0..*]
                }

                pred linked(source: Node , target: Node , ) {
                    next(source , target , )
                }
                """, """
                package test

                class Node {
                    refers next: Node[0..*]
                }

                pred linked(source: Node, target: Node,) {
                    next(source, target,)
                }
                """);
    }

    @Test
    void aBlankLineBetweenLiteralsStays() {
        assertFormatted("""
                package test

                class Node {
                    refers next: Node[0..*]
                }

                pred linked(source: Node, target: Node) {
                    next(source, target)

                    source != target
                }
                """);
    }

    @Test
    void classMembersDerivedByPatternsAreWrittenAsPatterns() {
        assertFormatted("""
                package test

                class Node {
                    refers next: Node[0..*]
                    refers label: string = "x"
                    derived refers successors: Node[0..*]{next(self,successors)}
                    error   pred  unlabelled( ){label(self)==nothing}
                }
                """, """
                package test

                class Node {
                    refers next: Node[0..*]
                    refers label: string = "x"
                    derived refers successors: Node[0..*] {
                        next(self, successors)
                    }
                    error pred unlabelled() {
                        label(self) == nothing
                    }
                }
                """);
    }

    private void assertFormatted(String toBeFormatted) {
        assertFormatted(toBeFormatted, toBeFormatted);
    }

    private void assertFormatted(String toBeFormatted, String expectation) {
        var parsedPackage = parseHelper.parse(toBeFormatted);
        parsedPackage.assertNoResourceErrors();
        var resource = (XtextResource) parsedPackage.getOxstsPackage().eResource();
        var request = formatterRequest
                .get()
                .setAllowIdentityEdits(true)
                .setTextRegionAccess(
                        regionAccessBuilder.get().forNodeModel(resource).create());

        var replacements = formatter.get().format(request);
        var formatted = request.getTextRegionAccess().getRewriter().renderToString(replacements);

        assertThat(formatted).isEqualTo(expectation);
    }
}
