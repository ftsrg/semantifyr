/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server;

import static org.assertj.core.api.Assertions.assertThat;

import hu.bme.mit.semantifyr.oxsts.lang.ide.InlineModels;
import hu.bme.mit.semantifyr.oxsts.lang.ide.MarkedText;
import hu.bme.mit.semantifyr.oxsts.lang.ide.OxstsLanguageServerTest;
import org.eclipse.lsp4j.HoverParams;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OxstsHoverTest extends OxstsLanguageServerTest {

    @BeforeEach
    void addLightsLibrary() {
        addLibraryFile(InlineModels.TRAFFIC_LIGHT_FILE_NAME, InlineModels.TRAFFIC_LIGHT);
    }

    private String hover(String members) throws Exception {
        return hover(MarkedText.of(InlineModels.crossing(members)));
    }

    private String hover(MarkedText model) throws Exception {
        var document = openModel(model.text());
        var hover = languageServer
                .hover(new HoverParams(document, model.position()))
                .get();
        return hover.getContents().getRight().getValue();
    }

    private static final String ROADS = """
            package example::roads

            class Road {
                refers next: Road[0..*]
            }

            """;

    @Test
    void hoverOnACallIntoALibraryClassShowsTheSignatureAndTheComment() throws Exception {
        var contents = hover("""
                tran switchToGreen() {
                    inline light.set<|>Color(LightColor::Green)
                }
                """);

        assertThat(contents).isEqualTo("""
                `example::lights::TrafficLight`

                ```oxsts
                tran setColor(color: LightColor)
                ```

                Switches the light.""");
    }

    @Test
    void hoverOnARedefinitionNamesTheRedefinedDeclarationAndInheritsItsComment() throws Exception {
        var model = MarkedText.of("""
                package example::crossing

                import example::lights

                class SlowLight : TrafficLight {
                    redefine tran set<|>Color(color: LightColor) {
                        self.color := LightColor::Yellow
                    }
                }
                """);
        var document = openModel(model.text());

        var hover = languageServer
                .hover(new HoverParams(document, model.position()))
                .get();

        assertThat(hover.getContents().getRight().getValue()).isEqualTo("""
                `example::crossing::SlowLight`

                ```oxsts
                redefine tran setColor(color: LightColor)
                ```

                Redefines `tran setColor(color: LightColor)` in `TrafficLight`.

                Switches the light.""");
    }

    @Test
    void hoverOnAnUndocumentedFeatureShowsItsTypeAndMultiplicity() throws Exception {
        var contents = hover("""
                tran switchToGreen() {
                    inline li<|>ght.setColor(LightColor::Green)
                }
                """);

        assertThat(contents).isEqualTo("""
                `example::crossing::Crossing`

                ```oxsts
                contains light: TrafficLight[1]
                ```""");
    }

    @Test
    void hoverOnAnArraySizedFromABindingShowsTheSizeAsWritten() throws Exception {
        var contents = hover("""
                refers capacity: int = 2
                var slots: int[capacity] := [0, ...]

                tran clear() {
                    sl<|>ots := [0, 0]
                }
                """);

        assertThat(contents).isEqualTo("""
                `example::crossing::Crossing`

                ```oxsts
                var slots: int[capacity]
                ```""");
    }

    @Test
    void hoverOnAParameterShowsItsType() throws Exception {
        var contents = hover("""
                tran switchTo(target: LightColor) {
                    inline light.setColor(tar<|>get)
                }
                """);

        assertThat(contents).isEqualTo("""
                `example::crossing::Crossing::switchTo`

                ```oxsts
                parameter target: LightColor
                ```""");
    }

    @Test
    void hoverOnACallShowsWhichParametersAreStatic() throws Exception {
        var contents = hover("""
                tran repeat(color: LightColor, static times: int) {
                    inline light.blink(color, times)
                }

                tran blinkRed() {
                    inline rep<|>eat(LightColor::Red, 2)
                }
                """);

        assertThat(contents).isEqualTo("""
                `example::crossing::Crossing`

                ```oxsts
                tran repeat(color: LightColor, static times: int)
                ```""");
    }

    @Test
    void hoverOnAnEnumLiteralShowsItsEnum() throws Exception {
        var contents = hover("""
                tran switchToGreen() {
                    inline light.setColor(LightColor::Gr<|>een)
                }
                """);

        assertThat(contents).isEqualTo("""
                `example::lights::LightColor`

                ```oxsts
                enum literal LightColor::Green
                ```""");
    }

    @Test
    void hoverOnACallOfAnUnnamedTransitionNamesTheClassOfTheResolvedRedefinition() throws Exception {
        var contents = hover("""
                tran step() {
                    inline light.ma<|>in()
                }
                """);

        assertThat(contents).isEqualTo("""
                `example::lights::TrafficLight`

                ```oxsts
                redefine tran
                ```

                Redefines `tran` in `Anything`.

                The main transition every class inherits, which defines the steps of the system.""");
    }

    @Test
    void hoverOnAPatternShowsItsDeclarationWithItsOwner() throws Exception {
        var contents = hover(MarkedText.of(ROADS + """
                error pred <|>looping(road: Road) {
                    next(road, road)
                }
                """));

        assertThat(contents).isEqualTo("""
                `example::roads`

                ```oxsts
                error pred looping(road: Road)
                ```""");
    }

    @Test
    void hoverOnAPatternVariableShowsItsTypeWithItsPattern() throws Exception {
        var contents = hover(MarkedText.of(ROADS + """
                pred twoSteps(source: Road, target: Road) {
                    next(source, mid<|>dle)
                    next(middle, target)
                }
                """));

        assertThat(contents).isEqualTo("""
                `example::roads::twoSteps`

                ```oxsts
                variable middle: Road
                ```""");
    }
}
