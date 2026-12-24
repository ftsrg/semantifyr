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
import org.eclipse.lsp4j.ParameterInformation;
import org.eclipse.lsp4j.SignatureHelp;
import org.eclipse.lsp4j.SignatureHelpParams;
import org.eclipse.lsp4j.SignatureInformation;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OxstsSignatureHelpTest extends OxstsLanguageServerTest {

    @BeforeEach
    void addLightsLibrary() {
        addLibraryFile(InlineModels.TRAFFIC_LIGHT_FILE_NAME, InlineModels.TRAFFIC_LIGHT);
    }

    private SignatureHelp signatureHelp(String members) throws Exception {
        return signatureHelp(MarkedText.of(InlineModels.crossing(members)));
    }

    private SignatureHelp signatureHelp(MarkedText model) throws Exception {
        var document = openModel(model.text());
        return languageServer
                .signatureHelp(new SignatureHelpParams(document, model.position()))
                .get();
    }

    private static String parameterLabel(String signatureLabel, ParameterInformation parameter) {
        var range = parameter.getLabel().getRight();
        return signatureLabel.substring(range.getFirst(), range.getSecond());
    }

    @Test
    void signatureHelpOnPositionalArgumentsHighlightsTheParameterAtTheCursor() throws Exception {
        var signatureHelp = signatureHelp("""
                tran blinkRed() {
                    inline light.blink(LightColor::Red, <|>2)
                }
                """);

        assertThat(signatureHelp.getSignatures()).singleElement().satisfies(signature -> {
            assertThat(signature.getLabel()).isEqualTo("blink(color: LightColor, times: int)");
            assertThat(signature.getParameters())
                    .extracting(parameter -> {
                        return parameterLabel(signature.getLabel(), parameter);
                    })
                    .containsExactly("color: LightColor", "times: int");
        });
        assertThat(signatureHelp.getActiveParameter()).isEqualTo(1);
    }

    @Test
    void signatureHelpOnANamedArgumentHighlightsTheNamedParameter() throws Exception {
        var signatureHelp = signatureHelp("""
                tran blinkRed() {
                    inline light.blink(times = 2, color = <|>LightColor::Red)
                }
                """);

        assertThat(signatureHelp.getSignatures()).singleElement().satisfies(signature -> {
            assertThat(signature.getLabel()).isEqualTo("blink(color: LightColor, times: int)");
        });
        assertThat(signatureHelp.getActiveParameter()).isEqualTo(0);
    }

    @Test
    void signatureHelpMarksAStaticParameter() throws Exception {
        var signatureHelp = signatureHelp("""
                tran repeat(color: LightColor, static times: int) {
                    inline light.blink(color, times)
                }

                tran blinkRed() {
                    inline repeat(LightColor::Red, <|>2)
                }
                """);

        assertThat(signatureHelp.getSignatures()).singleElement().satisfies(signature -> {
            assertThat(signature.getLabel()).isEqualTo("repeat(color: LightColor, static times: int)");
            assertThat(signature.getParameters())
                    .extracting(parameter -> {
                        return parameterLabel(signature.getLabel(), parameter);
                    })
                    .containsExactly("color: LightColor", "static times: int");
        });
    }

    @Test
    void signatureHelpInAPatternCallHighlightsTheParameterAtTheCursor() throws Exception {
        var signatureHelp = signatureHelp(MarkedText.of("""
                package example::roads

                class Road {
                    refers next: Road[0..*]
                }

                pred adjacent(source: Road, target: Road) {
                    next(source, target)
                }

                pred near(road: Road) {
                    adjacent(road, <|>_)
                }
                """));

        assertThat(signatureHelp.getSignatures()).singleElement().satisfies(signature -> {
            assertThat(signature.getLabel()).isEqualTo("adjacent(source: Road, target: Road)");
        });
        assertThat(signatureHelp.getActiveParameter()).isEqualTo(1);
    }

    @Test
    void signatureHelpInAFeatureCallListsTheColumnsOfEachArityTheFeatureAccepts() throws Exception {
        var signatureHelp = signatureHelp(MarkedText.of("""
                package example::roads

                class Road {
                    refers open: bool = true
                }

                pred blocked(road: Road) {
                    !open(<|>road)
                }
                """));

        assertThat(signatureHelp.getSignatures())
                .extracting(SignatureInformation::getLabel)
                .containsExactly("open(Road)", "open(Road, bool)");
        assertThat(signatureHelp.getActiveSignature()).isZero();
        assertThat(signatureHelp.getActiveParameter()).isZero();
    }
}
