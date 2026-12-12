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
                .filter(item -> item.getKind() != CompletionItemKind.Keyword)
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
                    Junction::ne<|>
                }
                """));
        var items = complete(model);

        var edit = item(items, "Junction::next").getTextEdit().getLeft();
        assertThat(edit.getNewText()).isEqualTo("Junction::next");
        assertThat(edit.getRange().getStart().getCharacter())
                .isEqualTo(model.position().getCharacter() - 12);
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
    void anArgumentOffersTheParametersAndTheVariablesOfThePattern() throws Exception {
        var items = complete(MarkedText.of(roadsWith("""
                pred connected(source: Road, target: Road) {
                    next(source, middle)
                    next(middle, <|>)
                }
                """)));

        assertThat(labels(items)).containsExactly("source", "target", "middle", "_");
        assertThat(item(items, "middle").getKind()).isEqualTo(CompletionItemKind.Variable);
        assertThat(items).extracting(CompletionItem::getLabel).doesNotContain("self");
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
    void aTermOffersTheParametersAndUsedVariablesBeforeTheSymbolsAndTheUnderscoreAfterThem() throws Exception {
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
        assertThat(labels).contains("load", "next", "_");
        assertThat(labels.indexOf("load")).isLessThan(labels.indexOf("_"));
        assertThat(labels.indexOf("next")).isLessThan(labels.indexOf("_"));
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
                    signal(road) == LightColor::<|>
                }
                """));
        var items = complete(model);

        assertThat(labels(items).subList(0, 3))
                .containsExactly("LightColor::Green", "LightColor::Red", "LightColor::Yellow");
        var edit = item(items, "LightColor::Green").getTextEdit().getLeft();
        assertThat(edit.getNewText()).isEqualTo("LightColor::Green");
        assertThat(edit.getRange().getStart().getCharacter())
                .isEqualTo(model.position().getCharacter() - 12);
        assertThat(edit.getRange().getEnd()).isEqualTo(model.position());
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
        var document = openModel(model.text());
        return languageServer
                .completion(new CompletionParams(document, model.position()))
                .get()
                .getRight()
                .getItems();
    }

    private static List<String> labels(List<CompletionItem> items) {
        return items.stream()
                .filter(item -> item.getKind() != CompletionItemKind.Keyword)
                .map(CompletionItem::getLabel)
                .toList();
    }

    private static CompletionItem item(List<CompletionItem> items, String label) {
        return items.stream()
                .filter(item -> item.getLabel().equals(label))
                .findFirst()
                .orElseThrow();
    }
}
