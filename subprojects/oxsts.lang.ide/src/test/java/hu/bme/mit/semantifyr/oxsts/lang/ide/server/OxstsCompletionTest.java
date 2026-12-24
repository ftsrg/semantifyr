/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server;

import static hu.bme.mit.semantifyr.oxsts.lang.ide.InlineModels.trafficLightWith;
import static org.assertj.core.api.Assertions.assertThat;

import hu.bme.mit.semantifyr.oxsts.lang.ide.MarkedText;
import hu.bme.mit.semantifyr.oxsts.lang.ide.OxstsLanguageServerTest;
import java.util.List;
import org.eclipse.lsp4j.CompletionItem;
import org.eclipse.lsp4j.CompletionItemKind;
import org.eclipse.lsp4j.CompletionParams;
import org.eclipse.lsp4j.InsertTextFormat;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.Range;
import org.junit.jupiter.api.Test;

class OxstsCompletionTest extends OxstsLanguageServerTest {

    @Test
    void containmentTypeOffersOnlyClasses() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains other: <|>
                }
                """)));

        assertThat(labels(items))
                .contains("TrafficLight", "Intersection", "Anything")
                .doesNotContain("bool", "int", "any", "LightColor");
        assertThat(item(items, "TrafficLight")).satisfies(item -> {
            assertThat(item.getKind()).isEqualTo(CompletionItemKind.Class);
            assertThat(item.getDetail()).isEqualTo("example::lights");
        });
    }

    @Test
    void referenceTypeOffersClassesDataTypesAndEnums() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    refers color: <|>
                }
                """)));

        assertThat(labels(items)).contains("TrafficLight", "bool", "LightColor");
        assertThat(item(items, "LightColor").getKind()).isEqualTo(CompletionItemKind.Enum);
    }

    @Test
    void expressionMemberOffersValuesAndNoTransitions() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight

                    redefine prop {
                        return EF (light.<|>)
                    }
                }
                """)));

        assertThat(labels(items)).containsExactlyInAnyOrder("children", "color", "isColor", "parent", "prop");
        assertThat(item(items, "color")).satisfies(item -> {
            assertThat(item.getKind()).isEqualTo(CompletionItemKind.Field);
            assertThat(item.getDetail()).isEqualTo("LightColor");
        });
        assertThat(item(items, "isColor")).satisfies(item -> {
            assertThat(item.getKind()).isEqualTo(CompletionItemKind.Function);
            assertThat(item.getDetail()).isEqualTo("isColor(color: LightColor): bool");
            assertThat(item.getTextEdit().getLeft().getNewText()).isEqualTo("isColor(${1:color})$0");
        });
    }

    @Test
    void statementStartOffersOnlyAssignableTargets() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight
                    var counter: int := 0

                    redefine tran {
                        <|>
                    }
                }
                """)));

        assertThat(labels(items)).containsExactlyInAnyOrder("children", "counter", "light", "parent");
    }

    @Test
    void inlineStatementOffersTransitionsAndInstanceFeatures() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight
                    var counter: int := 0

                    redefine tran {
                        inline <|>
                    }
                }
                """)));

        assertThat(labels(items)).contains("light", "main", "init").doesNotContain("counter", "prop", "Case");
    }

    @Test
    void inlineCallInsertsTheTransitionWithItsParameters() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight

                    redefine tran {
                        inline light.<|>
                    }
                }
                """)));

        assertThat(item(items, "setColor")).satisfies(item -> {
            assertThat(item.getKind()).isEqualTo(CompletionItemKind.Method);
            assertThat(item.getDetail()).isEqualTo("setColor(color: LightColor)");
            assertThat(item.getTextEdit().getLeft().getNewText()).isEqualTo("setColor(${1:color})$0");
            assertThat(item.getInsertTextFormat()).isEqualTo(InsertTextFormat.Snippet);
        });
        assertThat(item(items, "main").getTextEdit().getLeft().getNewText()).isEqualTo("main()$0");
    }

    @Test
    void callArgumentOffersTheNamedArgumentAndValuesOfTheParameterTypeFirst() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight

                    redefine tran {
                        inline light.setColor(<|>)
                    }
                }
                """)));

        var proposals = items.stream()
                .filter(item -> {
                    return item.getKind() != CompletionItemKind.Keyword;
                })
                .toList();
        assertThat(proposals.getFirst().getLabel()).isEqualTo("color =");
        assertThat(proposals.subList(1, 7))
                .extracting(CompletionItem::getKind)
                .containsOnly(CompletionItemKind.EnumMember);
        assertThat(item(items, "color =")).satisfies(item -> {
            assertThat(item.getTextEdit().getLeft().getNewText()).isEqualTo("color = ");
            assertThat(item.getDetail()).isEqualTo("LightColor");
        });
        assertThat(item(items, "LightColor::Red").getKind()).isEqualTo(CompletionItemKind.EnumMember);
        assertThat(labels(items)).doesNotContain("value", "\"value\"", "main", "TrafficLight", "VerificationCase");
    }

    @Test
    void propertyArgumentInAnExpressionOffersTheNamedArgument() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight

                    redefine prop {
                        return EF (light.isColor(<|>))
                    }
                }
                """)));

        assertThat(labels(items).getFirst()).isEqualTo("color =");
    }

    @Test
    void redefineTransitionOffersTheInheritedSignaturesWithoutInit() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class SlowLight : TrafficLight {
                    redefine tran <|>
                }
                """)));

        assertThat(labels(items))
                .containsExactlyInAnyOrder("setColor(color: LightColor)", "blink(color: LightColor, times: int)");
        assertThat(item(items, "setColor(color: LightColor)")
                        .getTextEdit()
                        .getLeft()
                        .getNewText())
                .isEqualTo("setColor(color: LightColor) {\n\t$0\n}");
    }

    @Test
    void redefineTransitionKeepsAStaticParameter() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Pulsing {
                    tran pulse(static times: int) {
                    }
                }

                class SlowPulsing : Pulsing {
                    redefine tran <|>
                }
                """)));

        assertThat(item(items, "pulse(static times: int)")
                        .getTextEdit()
                        .getLeft()
                        .getNewText())
                .isEqualTo("pulse(static times: int) {\n\t$0\n}");
    }

    @Test
    void classBodyOffersRedefinitionsOfInheritedMembers() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class SlowLight : TrafficLight {
                    redefine tran setColor(color: LightColor) {
                        self.color := color
                    }

                    <|>
                }
                """)));

        assertThat(labels(items))
                .contains(
                        "redefine tran blink(color: LightColor, times: int)",
                        "redefine prop isColor(color: LightColor): bool",
                        "redefine tran",
                        "redefine init")
                .doesNotContain("redefine tran setColor(color: LightColor)");
        assertThat(item(items, "redefine prop isColor(color: LightColor): bool"))
                .satisfies(item -> {
                    assertThat(item.getKind()).isEqualTo(CompletionItemKind.Function);
                    assertThat(item.getDetail()).isEqualTo("TrafficLight");
                    assertThat(item.getTextEdit().getLeft().getNewText())
                            .isEqualTo("redefine prop isColor(color: LightColor): bool {\n\treturn $0\n}");
                });
    }

    @Test
    void classBodyOffersAnAbstractFeatureAsContainsAndRefersRedefinitions() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                abstract class LightHolder {
                    features light: TrafficLight
                }

                class ConcreteLightHolder : LightHolder {
                    <|>
                }
                """)));

        assertThat(labels(items))
                .contains("redefine contains light: TrafficLight", "redefine refers light: TrafficLight")
                .doesNotContain("redefine features light: TrafficLight");
        assertThat(item(items, "redefine refers light: TrafficLight")).satisfies(item -> {
            assertThat(item.getKind()).isEqualTo(CompletionItemKind.Property);
            assertThat(item.getDetail()).isEqualTo("LightHolder");
            assertThat(item.getTextEdit().getLeft().getNewText()).isEqualTo("redefine refers light: TrafficLight");
        });
    }

    @Test
    void classBodyAfterAFeatureOffersTheRedefinitionsOfTheClassNotOfTheFeatureType() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight
                    <|>
                }
                """)));

        assertThat(labels(items))
                .contains("redefine tran", "redefine init")
                .doesNotContain("redefine tran setColor(color: LightColor)");
    }

    @Test
    void aLiteralAfterATransitiveClosureOffersThePatternSymbols() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Road {
                    refers next: Road[0..*]
                }

                pred connected(source: Road, target: Road) {
                    next+(source, target)
                    <|>
                }
                """)));

        assertThat(labels(items)).contains("Road", "next");
    }

    @Test
    void aLiteralOffersTheSymbolsAPatternCallsAndTheFeaturesAlsoAsMembersOfTheirClasses() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    <|>
                }
                """)));

        assertThat(labels(items))
                .contains(
                        "next",
                        "lights",
                        "bypass",
                        "Road",
                        "adjacent",
                        "Road::next",
                        "Junction::next",
                        "Junction::crossing")
                .doesNotContain(
                        "connected",
                        "jammed",
                        "Junction::jammed",
                        "color",
                        "setColor",
                        "LightColor",
                        "LightColor::Red",
                        "int",
                        "Control",
                        "example::lights");
    }

    @Test
    void aLiteralRanksFeaturesThenPatternsThenClassesThenQualifiedNames() throws Exception {
        var labels = labels(complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    <|>
                }
                """))));

        assertThat(labels.indexOf("next")).isLessThan(labels.indexOf("adjacent"));
        assertThat(labels.indexOf("adjacent")).isLessThan(labels.indexOf("Road"));
        assertThat(labels.indexOf("Road")).isLessThan(labels.indexOf("Road::next"));
    }

    @Test
    void aFeatureIsCompletedAfterItsClass() throws Exception {
        var model = MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    <|>Junction::ne<|>
                }
                """));
        var items = complete(model.text(), model.positions().getLast());

        var edit = item(items, "Junction::next").getTextEdit().getLeft();
        assertThat(edit.getNewText()).isEqualTo("Junction::next($0)");
        assertThat(edit.getRange().getStart()).isEqualTo(model.positions().getFirst());
    }

    @Test
    void theFirstColonOfAQualifierOffersTheFeaturesOfItsClassReplacingTheClass() throws Exception {
        var model = MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    <|>Junction:<|>
                }
                """));
        var items = complete(model.text(), model.positions().getLast());

        assertThat(labels(items)).contains("Junction::next").allSatisfy(label -> {
            assertThat(label).startsWith("Junction::");
        });
        var edit = item(items, "Junction::next").getTextEdit().getLeft();
        assertThat(edit.getRange())
                .isEqualTo(new Range(
                        model.positions().getFirst(), model.positions().getLast()));
    }

    @Test
    void theColonAfterAFeatureNameOffersTypes() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    refers color:<|>
                }
                """)));

        assertThat(labels(items)).contains("TrafficLight", "bool", "LightColor");
    }

    @Test
    void aLiteralProposesAPatternAsAFunctionAndInsertsACallOfAFeatureOrAClass() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    <|>
                }
                """)));

        assertThat(item(items, "adjacent")).satisfies(item -> {
            assertThat(item.getKind()).isEqualTo(CompletionItemKind.Function);
            assertThat(item.getDetail()).isEqualTo("adjacent(source: Road, target: Road)");
        });
        assertThat(item(items, "next")).satisfies(item -> {
            assertThat(item.getTextEdit().getLeft().getNewText()).isEqualTo("next($0)");
            assertThat(item.getInsertTextFormat()).isEqualTo(InsertTextFormat.Snippet);
        });
        assertThat(item(items, "Road").getTextEdit().getLeft().getNewText()).isEqualTo("Road($0)");
    }

    @Test
    void anEnumerationLiteralIsOfferedAfterItsEnumeration() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred red(road: Road) {
                    signal(road) == LightColor::R<|>
                }
                """)));

        assertThat(item(items, "LightColor::Red").getKind()).isEqualTo(CompletionItemKind.EnumMember);
    }

    @Test
    void anArgumentOffersTheParametersAndTheVariablesOfThePatternWithTheirTypes() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    next(source, middle)
                    next(middle, <|>)
                }
                """)));

        assertThat(labels(items)).containsExactly("source", "target", "middle", "_");
        assertThat(item(items, "middle")).satisfies(item -> {
            assertThat(item.getKind()).isEqualTo(CompletionItemKind.Variable);
            assertThat(item.getDetail()).isEqualTo("Road");
        });
        assertThat(item(items, "source").getDetail()).isEqualTo("Road");
        assertThat(items).extracting(CompletionItem::getLabel).doesNotContain("self");
    }

    @Test
    void theFirstArgumentOfACallOffersOnlyVariables() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    next(<|>)
                }
                """)));

        assertThat(labels(items)).containsExactly("source", "target", "_");
    }

    @Test
    void theFirstArgumentOfACallInATermOffersOnlyVariables() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred same(source: Road, target: Road) {
                    signal(source) == signal(<|>)
                }
                """)));

        assertThat(labels(items)).containsExactly("source", "target", "_");
    }

    @Test
    void theFirstArgumentOfAClosureBeingTypedOffersOnlyVariables() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred reachable(source: Road, target: Road) {
                    next+(<|>)
                }
                """)));

        assertThat(labels(items)).containsExactly("source", "target", "_");
    }

    @Test
    void theFirstArgumentOfAClosureBeingTypedOffersTheVariablesItMatchesAndTheNameBeingTyped() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred reachable(source: Road, target: Road) {
                    next+(a<|>)
                }
                """)));

        assertThat(labels(items)).containsExactly("target", "a");
    }

    @Test
    void anArgumentOffersTheNameBeingTypedAfterTheVariablesItMatches() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    next(source, middle)
                    next(middle, mid<|>)
                }
                """)));

        assertThat(labels(items)).containsExactly("middle", "mid");
    }

    @Test
    void anArgumentOfADerivedFeatureOffersItsHolderAndItsValue() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                class Loop : Road {
                    derived refers successors: Road[0..*] {
                        next(self, <|>)
                    }
                }
                """)));

        assertThat(items).extracting(CompletionItem::getLabel).containsExactly("self", "successors", "_", ")");
    }

    @Test
    void aTermOffersTheParametersAndUsedVariablesBeforeTheSymbolsAndNoUnderscore() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                class Truck {
                    refers load: int = 1

                    error pred overloaded() {
                        sum { load(self, weight) -> <|> } > 10
                    }
                }
                """)));

        var labels = labels(items);
        assertThat(labels.subList(0, 2)).containsExactly("self", "weight");
        assertThat(labels).contains("load", "next").doesNotContain("_");
        assertThat(items).filteredOn(CompletionItem::getLabel, "self").hasSize(1);
    }

    @Test
    void aTermRanksTheCallsAboveTheNameBeingTyped() throws Exception {
        var labels = labels(complete(MarkedText.of(roadsWith("""
                pred busy(road: Road) {
                    next(road, nearest)
                    count { next(nearest, _) } > ne<|>
                }
                """))));

        assertThat(labels).contains("next", "ne");
        assertThat(labels.indexOf("nearest")).isZero();
        assertThat(labels.indexOf("next")).isLessThan(labels.indexOf("ne"));
    }

    @Test
    void aTermRanksTheEnumerationLiteralsAfterTheCallsAndAboveTheNameBeingTyped() throws Exception {
        var labels = labels(complete(MarkedText.of(roadsWith("""
                pred red(road: Road) {
                    signal(road) == Re<|>
                }
                """))));

        assertThat(labels).contains("Road::next", "LightColor::Red", "Re");
        assertThat(labels.indexOf("Road::next")).isLessThan(labels.indexOf("LightColor::Red"));
        assertThat(labels.indexOf("LightColor::Red")).isLessThan(labels.indexOf("Re"));
    }

    @Test
    void aPatternParameterTypeOffersClassesEnumerationsAndThePrimitiveTypes() throws Exception {
        var labels = labels(complete(MarkedText.of(roadsWith("""
                pred lit(road: <|>) {
                    next(road, _)
                }
                """))));

        assertThat(labels)
                .contains("Road", "Anything", "LightColor", "int", "real", "bool", "string")
                .doesNotContain("any", "clock", "Control", "road");
    }

    @Test
    void anEmptyBlockAfterAFeatureOffersThePatternSymbolsBesideTheInnerFeatures() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                class Highway : Road {
                    refers far: Road[0..*] {
                        <|>
                    }
                }
                """)));

        assertThat(items).extracting(CompletionItem::getLabel).contains("next", "adjacent", "refers", "contains");
    }

    @Test
    void anAggregationBodyOffersThePatternSymbols() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred busy(road: Road) {
                    count { <|> } > 1
                }
                """)));

        assertThat(labels(items)).contains("next", "Road", "adjacent");
    }

    @Test
    void aBareQualifierInAPatternOffersTheLiteralsOfItsEnumeration() throws Exception {
        var model = MarkedText.of(roadsWith("""
                pred red(road: Road) {
                    signal(road) == <|>LightColor::<|>
                }
                """));
        var items = complete(model.text(), model.positions().getLast());

        assertThat(labels(items).subList(0, 3))
                .containsExactly("LightColor::Green", "LightColor::Red", "LightColor::Yellow");
        var edit = item(items, "LightColor::Green").getTextEdit().getLeft();
        assertThat(edit.getNewText()).isEqualTo("LightColor::Green");
        assertThat(edit.getRange())
                .isEqualTo(new Range(
                        model.positions().getFirst(), model.positions().getLast()));
    }

    @Test
    void aBarePackageQualifiedEnumerationOffersItsLiteralsReplacingFromThePackage() throws Exception {
        var model = MarkedText.of(roadsWith("""
                pred red(road: Road) {
                    signal(road) == <|>example::lights::LightColor::<|>
                }
                """));
        var items = complete(model.text(), model.positions().getLast());

        var edit = item(items, "example::lights::LightColor::Red").getTextEdit().getLeft();
        assertThat(edit.getNewText()).isEqualTo("example::lights::LightColor::Red");
        assertThat(edit.getRange())
                .isEqualTo(new Range(
                        model.positions().getFirst(), model.positions().getLast()));
    }

    @Test
    void aBareQualifierAsALiteralOffersTheFeaturesOfItsClass() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    Junction::<|>
                }
                """)));

        assertThat(labels(items))
                .contains("Junction::crossing", "Junction::lights", "Junction::next", "Junction::signal")
                .allSatisfy(label -> {
                    assertThat(label).startsWith("Junction::");
                });
    }

    @Test
    void aBarePackageQualifiedClassOffersItsFeaturesReplacingFromThePackage() throws Exception {
        var model = MarkedText.of("""
                package probe

                class Node {
                    refers next: Node[0..*]
                }

                pred linked(source: Node, target: Node) {
                    <|>probe::Node::<|>
                }
                """);
        var items = complete(model.text(), model.positions().getLast());

        var edit = item(items, "probe::Node::next").getTextEdit().getLeft();
        assertThat(edit.getNewText()).isEqualTo("probe::Node::next($0)");
        assertThat(edit.getRange())
                .isEqualTo(new Range(
                        model.positions().getFirst(), model.positions().getLast()));
    }

    @Test
    void aBareQualifierInAnExpressionOffersTheLiteralsOfItsEnumeration() throws Exception {
        var items = complete(MarkedText.of(trafficLightWith("""
                class Case {
                    contains light: TrafficLight

                    prop {
                        return light.color == LightColor::<|>
                    }
                }
                """)));

        assertThat(labels(items))
                .contains("LightColor::Green", "LightColor::Red", "LightColor::Yellow")
                .allSatisfy(label -> {
                    assertThat(label).contains("LightColor::");
                });
    }

    private static String roadsWith(String patterns) {
        return trafficLightWith("""
                class Road {
                    refers next: Road[0..*]
                    refers signal: LightColor = LightColor::Red
                    contains lights: TrafficLight[0..*]
                }

                class Junction : Road {
                    contains crossing: Intersection {
                        contains bypass: Road
                    }

                    error pred jammed() {
                        next(self, self)
                    }
                }

                pred adjacent(source: Road, target: Road) {
                    next(source, target)
                }

                """ + patterns);
    }

    private List<CompletionItem> complete(MarkedText model) throws Exception {
        return complete(model.text(), model.position());
    }

    private List<CompletionItem> complete(String text, Position position) throws Exception {
        var document = openModel(text);
        return languageServer
                .completion(new CompletionParams(document, position))
                .get()
                .getRight()
                .getItems();
    }

    private static List<String> labels(List<CompletionItem> items) {
        return items.stream()
                .filter(item -> {
                    return item.getKind() != CompletionItemKind.Keyword;
                })
                .map(CompletionItem::getLabel)
                .toList();
    }

    private static CompletionItem item(List<CompletionItem> items, String label) {
        return items.stream()
                .filter(item -> {
                    return item.getLabel().equals(label);
                })
                .findFirst()
                .orElseThrow();
    }
}
