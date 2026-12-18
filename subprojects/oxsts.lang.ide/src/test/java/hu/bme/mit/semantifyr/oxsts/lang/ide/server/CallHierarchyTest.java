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
import org.eclipse.lsp4j.CallHierarchyIncomingCallsParams;
import org.eclipse.lsp4j.CallHierarchyItem;
import org.eclipse.lsp4j.CallHierarchyOutgoingCallsParams;
import org.eclipse.lsp4j.CallHierarchyPrepareParams;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.SymbolKind;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.junit.jupiter.api.Test;

class CallHierarchyTest extends OxstsLanguageServerTest {

    private final MarkedText lamps = MarkedText.of(MarkedText.markEvery(InlineModels.LAMP_LIBRARY, "toggle("));

    private final MarkedText garage = MarkedText.of("""
            package example::garage

            import example::library

            class GarageLamp : Lamp {
                redefine tran toggle() {
                    self.on := false
                }
            }

            @VerificationCase
            class Garage {
                contains lamp: Lamp[1]
                contains garageLamp: GarageLamp[1]

                tran reset() {
                    inline lamp.<|>toggle()
                }

                <|>redefine tran {
                    inline lamp.<|>toggle()
                    inline garageLamp.<|>toggle()
                    inline <|>reset()
                }

                var lit: bool := lamp.<|>isOn()

                redefine prop {
                    return true
                }
            }
            """);

    private final MarkedText roads = MarkedText.of("""
            package example::roads

            class Road {
                refers next: Road[0..*]

                derived refers twoSteps: Road[0..*] {
                    next(self, middle)
                    next(middle, twoSteps)
                }
            }

            pred <|>adjacent(source: Road, target: Road) {
                next(source, target)
            }

            pred <|>near(road: Road) {
                <|>adjacent(road, other)
                <|>twoSteps(other, _)
            }
            """);

    @Test
    void incomingCallsOfALibraryTransitionIncludeTheCallsThroughItsRedefiner() throws Exception {
        var lampsUri = addLibraryFile(InlineModels.LAMP_LIBRARY_FILE_NAME, lamps.text());
        var document = openModel(garage.text());

        var toggle = prepare(document, garage.positions().getFirst());

        assertThat(toggle.getName()).isEqualTo("toggle");
        assertThat(toggle.getUri()).isEqualTo(lampsUri);
        assertThat(toggle.getSelectionRange().getStart()).isEqualTo(lamps.position());

        var incoming = languageServer
                .callHierarchyIncomingCalls(new CallHierarchyIncomingCallsParams(toggle))
                .get();

        assertThat(incoming).hasSize(2);
        assertThat(incoming).anySatisfy(call -> {
            assertThat(call.getFrom().getName()).isEqualTo("reset");
            assertThat(call.getFrom().getUri()).isEqualTo(document.getUri());
            assertThat(call.getFromRanges())
                    .containsExactly(callRange(garage.positions().getFirst(), "toggle"));
        });
        assertThat(incoming).anySatisfy(call -> {
            assertThat(call.getFrom().getName()).isEqualTo("main");
            assertThat(call.getFrom().getDetail()).isEqualTo("example::garage::Garage");
            assertThat(call.getFromRanges())
                    .containsExactlyInAnyOrder(
                            callRange(garage.positions().get(2), "toggle"),
                            callRange(garage.positions().get(3), "toggle"));
        });

        var isOn = prepare(document, garage.positions().get(5));

        assertThat(isOn.getKind()).isEqualTo(SymbolKind.Function);

        var initializerCalls = languageServer
                .callHierarchyIncomingCalls(new CallHierarchyIncomingCallsParams(isOn))
                .get();

        assertThat(initializerCalls).singleElement().satisfies(call -> {
            assertThat(call.getFrom().getName()).isEqualTo("lit");
            assertThat(call.getFrom().getKind()).isEqualTo(SymbolKind.Variable);
            assertThat(call.getFromRanges())
                    .containsExactly(callRange(garage.positions().get(5), "isOn"));
        });
    }

    @Test
    void outgoingCallsOfACaseMainAreEveryCallInItsBody() throws Exception {
        var lampsUri = addLibraryFile(InlineModels.LAMP_LIBRARY_FILE_NAME, lamps.text());
        var document = openModel(garage.text());

        var main = prepare(document, garage.positions().get(1));

        assertThat(main.getName()).isEqualTo("main");

        var outgoing = languageServer
                .callHierarchyOutgoingCalls(new CallHierarchyOutgoingCallsParams(main))
                .get();

        assertThat(outgoing).hasSize(3);
        assertThat(outgoing).anySatisfy(call -> {
            assertThat(call.getTo().getUri()).isEqualTo(lampsUri);
            assertThat(call.getTo().getDetail()).isEqualTo("example::library::Lamp");
            assertThat(call.getTo().getKind()).isEqualTo(SymbolKind.Method);
            assertThat(call.getFromRanges())
                    .containsExactly(callRange(garage.positions().get(2), "toggle"));
        });
        assertThat(outgoing).anySatisfy(call -> {
            assertThat(call.getTo().getUri()).isEqualTo(document.getUri());
            assertThat(call.getTo().getDetail()).isEqualTo("example::garage::GarageLamp");
            assertThat(call.getFromRanges())
                    .containsExactly(callRange(garage.positions().get(3), "toggle"));
        });
        assertThat(outgoing).anySatisfy(call -> {
            assertThat(call.getTo().getName()).isEqualTo("reset");
            assertThat(call.getFromRanges())
                    .containsExactly(callRange(garage.positions().get(4), "reset"));
        });
    }

    @Test
    void incomingCallsOfAPatternAreItsCallsInOtherPatterns() throws Exception {
        var document = openModel(roads.text());

        var adjacent = prepare(document, roads.positions().getFirst());

        assertThat(adjacent.getName()).isEqualTo("adjacent");
        assertThat(adjacent.getKind()).isEqualTo(SymbolKind.Function);

        var incoming = languageServer
                .callHierarchyIncomingCalls(new CallHierarchyIncomingCallsParams(adjacent))
                .get();

        assertThat(incoming).singleElement().satisfies(call -> {
            assertThat(call.getFrom().getName()).isEqualTo("near");
            assertThat(call.getFromRanges())
                    .containsExactly(callRange(roads.positions().get(2), "adjacent"));
        });
    }

    @Test
    void outgoingCallsOfAPatternAreThePatternsAndDerivedFeaturesItCalls() throws Exception {
        var document = openModel(roads.text());

        var near = prepare(document, roads.positions().get(1));

        var outgoing = languageServer
                .callHierarchyOutgoingCalls(new CallHierarchyOutgoingCallsParams(near))
                .get();

        assertThat(outgoing)
                .extracting(call -> {
                    return call.getTo().getName();
                })
                .containsExactlyInAnyOrder("adjacent", "twoSteps");
        assertThat(outgoing).anySatisfy(call -> {
            assertThat(call.getTo().getName()).isEqualTo("twoSteps");
            assertThat(call.getFromRanges())
                    .containsExactly(callRange(roads.positions().get(3), "twoSteps"));
        });
    }

    private CallHierarchyItem prepare(TextDocumentIdentifier document, Position position) throws Exception {
        var items = languageServer
                .prepareCallHierarchy(new CallHierarchyPrepareParams(document, position))
                .get();
        assertThat(items).hasSize(1);
        return items.getFirst();
    }

    private static Range callRange(Position start, String name) {
        return new Range(start, new Position(start.getLine(), start.getCharacter() + name.length()));
    }
}
