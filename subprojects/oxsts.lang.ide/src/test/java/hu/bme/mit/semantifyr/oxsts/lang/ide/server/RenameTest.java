/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server;

import static hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import hu.bme.mit.semantifyr.oxsts.lang.ide.InlineModels;
import hu.bme.mit.semantifyr.oxsts.lang.ide.MarkedText;
import hu.bme.mit.semantifyr.oxsts.lang.ide.OxstsLanguageServerTest;
import java.util.List;
import java.util.concurrent.ExecutionException;
import org.eclipse.lsp4j.Position;
import org.eclipse.lsp4j.Range;
import org.eclipse.lsp4j.RenameParams;
import org.eclipse.lsp4j.TextDocumentIdentifier;
import org.eclipse.lsp4j.TextEdit;
import org.eclipse.lsp4j.WorkspaceEdit;
import org.eclipse.lsp4j.jsonrpc.ResponseErrorException;
import org.junit.jupiter.api.Test;

class RenameTest extends OxstsLanguageServerTest {

    @Test
    void renameOfARedefinedTransitionRenamesItsRedefinitionsAndEditsOnlyNames() throws Exception {
        var model = MarkedText.of(MarkedText.markEvery(InlineModels.TRAFFIC_LIGHT, "setColor"));
        var document = openModel(model.text());

        var edit = rename(document, model.positions().getFirst(), "switchColor");

        assertThat(edit.getChanges()).containsOnlyKeys(document.getUri());
        assertThat(edit.getChanges().get(document.getUri()))
                .containsExactlyInAnyOrderElementsOf(nameEdits(model.positions(), "setColor", "switchColor"));
    }

    @Test
    void renameOfARedefinitionRenamesTheRedefinedTransition() throws Exception {
        var model = MarkedText.of(MarkedText.markEvery(InlineModels.TRAFFIC_LIGHT, "setColor"));
        var document = openModel(model.text());

        var edit = rename(document, model.positions().get(3), "switchColor");

        assertThat(edit.getChanges().get(document.getUri()))
                .containsExactlyInAnyOrderElementsOf(nameEdits(model.positions(), "setColor", "switchColor"));
    }

    @Test
    void renameOfARedefinitionInTheModelRenamesTheRedefinedTransitionInALibrary() throws Exception {
        var library = MarkedText.of(MarkedText.markEvery(InlineModels.LAMP_LIBRARY, "toggle("));
        var libraryUri = addLibraryFile(InlineModels.LAMP_LIBRARY_FILE_NAME, library.text());
        var model = MarkedText.of(MarkedText.markEvery(testModel(getClass(), "garage.semantifyr"), "toggle("));
        var document = openModel(model.text());

        var edit = rename(document, model.positions().getFirst(), "flip");

        assertThat(edit.getChanges()).containsOnlyKeys(document.getUri(), libraryUri);
        assertThat(edit.getChanges().get(document.getUri()))
                .containsExactlyInAnyOrderElementsOf(nameEdits(model.positions(), "toggle", "flip"));
        assertThat(edit.getChanges().get(libraryUri))
                .containsExactlyInAnyOrderElementsOf(nameEdits(library.positions(), "toggle", "flip"));
    }

    @Test
    void renameToANameTheClassAlreadyDeclaresIsRefused() {
        var model = MarkedText.of(MarkedText.markEvery(InlineModels.TRAFFIC_LIGHT, "setColor"));
        var document = openModel(model.text());

        assertThatThrownBy(() -> {
                    rename(document, model.positions().getFirst(), "color");
                })
                .cause()
                .isInstanceOf(ResponseErrorException.class)
                .hasMessage("example::lights::TrafficLight already declares color");
    }

    @Test
    void renameThatAnEarlierImportWouldCaptureIsRefused() {
        addLibraryFile("A.semantifyr", """
                package example::a

                class Widget {
                }
                """);
        addLibraryFile("B.semantifyr", """
                package example::b

                class Gadget {
                }
                """);
        var model = MarkedText.of("""
                package example::main

                import example::b
                import example::a

                class Holder {
                    contains widget: <|>Widget
                }
                """);
        var document = openModel(model.text());

        assertThatThrownBy(() -> {
                    rename(document, model.position(), "Gadget");
                })
                .cause()
                .isInstanceOf(ResponseErrorException.class)
                .hasMessage("Gadget in snippet.semantifyr already refers to example::b::Gadget");
    }

    @Test
    void renameOfAnUnnamedTransitionIsRefused() {
        var model = MarkedText.of(MarkedText.markEvery(InlineModels.TRAFFIC_LIGHT, "redefine tran {", "main()"));
        var document = openModel(model.text());

        assertThatThrownBy(() -> {
                    rename(document, model.positions().get(2), "toggle");
                })
                .cause()
                .isInstanceOf(ResponseErrorException.class)
                .hasMessage("main has no name of its own to rename");
    }

    @Test
    void renameOfAPatternVariableEditsItsUsesAndNotTheVariableOfThatNameInAnotherBlock() throws Exception {
        var model = MarkedText.of("""
                package example::roads

                class Road {
                    refers next: Road[0..*]
                }

                pred twoSteps(source: Road, target: Road) {
                    next(source, <|>middle)
                    next(<|>middle, target)
                } or {
                    next(source, middle)
                    next(middle, target)
                }
                """);
        var document = openModel(model.text());

        var edit = rename(document, model.positions().getFirst(), "hop");

        assertThat(edit.getChanges().get(document.getUri()))
                .containsExactlyInAnyOrderElementsOf(nameEdits(model.positions(), "middle", "hop"));
    }

    @Test
    void renameOfAPatternVariableToTheNameOfAVariableOfANestedQuantifierIsRefused() {
        var model = MarkedText.of("""
                package example::roads

                class Road {
                    refers next: Road[0..*]
                }

                pred stuck(source: Road) {
                    next(source, <|>middle)
                    !next(middle, other)
                }
                """);
        var document = openModel(model.text());

        assertThatThrownBy(() -> {
                    rename(document, model.position(), "other");
                })
                .cause()
                .isInstanceOf(ResponseErrorException.class)
                .hasMessage("example::roads::stuck already has a variable named other");
    }

    @Test
    void renameOfSelfOrOfUnderscoreAndRenameToThemAreRefused() {
        var model = MarkedText.of("""
                package example::roads

                class Road {
                    refers next: Road[0..*]

                    error pred looping() {
                        next(<|>self, <|>_)
                        next(<|>middle, self)
                    }
                }
                """);
        var document = openModel(model.text());
        var positions = model.positions();

        assertThatThrownBy(() -> {
                    rename(document, positions.get(0), "this");
                })
                .cause()
                .hasMessage("self cannot be renamed");
        assertThatThrownBy(() -> {
                    rename(document, positions.get(1), "other");
                })
                .cause()
                .hasMessage("_ cannot be renamed");
        assertThatThrownBy(() -> {
                    rename(document, positions.get(2), "self");
                })
                .cause()
                .hasMessage("A pattern variable cannot be named self");
        assertThatThrownBy(() -> {
                    rename(document, positions.get(2), "_");
                })
                .cause()
                .hasMessage("A pattern variable cannot be named _");
    }

    @Test
    void renameOfAPatternParameterEditsItsUsesInEveryBlock() throws Exception {
        var model = MarkedText.of("""
                package example::roads

                class Road {
                    refers next: Road[0..*]
                }

                pred twoSteps(<|>source: Road, target: Road) {
                    next(<|>source, middle)
                    next(middle, target)
                } or {
                    next(<|>source, target)
                }
                """);
        var document = openModel(model.text());

        var edit = rename(document, model.positions().getFirst(), "origin");

        assertThat(edit.getChanges().get(document.getUri()))
                .containsExactlyInAnyOrderElementsOf(nameEdits(model.positions(), "source", "origin"));
    }

    @Test
    void renameOfAPatternParameterOrOfADerivedFeatureToTheNameOfAVariableOfItsBodyIsRefused() {
        var model = MarkedText.of("""
                package example::roads

                class Road {
                    refers next: Road[0..*]

                    derived refers <|>twoSteps: Road[0..*] {
                        next(self, middle)
                        next(middle, twoSteps)
                    }
                }

                pred adjacent(<|>source: Road, target: Road) {
                    next(source, middle)
                    next(middle, target)
                }
                """);
        var document = openModel(model.text());

        assertThatThrownBy(() -> {
                    rename(document, model.positions().getFirst(), "middle");
                })
                .cause()
                .hasMessage("example::roads::Road::twoSteps already has a variable named middle");
        assertThatThrownBy(() -> {
                    rename(document, model.positions().getLast(), "middle");
                })
                .cause()
                .hasMessage("example::roads::adjacent already has a variable named middle");
    }

    private WorkspaceEdit rename(TextDocumentIdentifier document, Position position, String newName)
            throws InterruptedException, ExecutionException {
        return languageServer
                .rename(new RenameParams(document, position, newName))
                .get();
    }

    private static List<TextEdit> nameEdits(List<Position> starts, String oldName, String newName) {
        return starts.stream()
                .map(start -> {
                    var end = new Position(start.getLine(), start.getCharacter() + oldName.length());
                    return new TextEdit(new Range(start, end), newName);
                })
                .toList();
    }
}
