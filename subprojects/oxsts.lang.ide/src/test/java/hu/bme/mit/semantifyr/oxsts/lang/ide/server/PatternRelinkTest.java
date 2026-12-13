/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server;

import static org.assertj.core.api.Assertions.assertThat;

import hu.bme.mit.semantifyr.oxsts.lang.ide.OxstsLanguageServerTest;
import java.util.List;
import org.eclipse.lsp4j.DiagnosticSeverity;
import org.eclipse.lsp4j.DidChangeTextDocumentParams;
import org.eclipse.lsp4j.TextDocumentContentChangeEvent;
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier;
import org.eclipse.xtext.diagnostics.Diagnostic;
import org.junit.jupiter.api.Test;

class PatternRelinkTest extends OxstsLanguageServerTest {

    private static final String PATTERNS = """
            package test

            pred small(queue: Anything) {
                capacity(queue) < 3
            }
            """;

    private static final String IMPORTING_PATTERNS = """
            package test::patterns

            import test::queues

            pred small(queue: Anything) {
                capacity(queue) < 3
            }
            """;

    @Test
    void aFeatureAPatternNamesBySimpleNameIsRelinkedWhenItsClassChangesInAnotherFile() {
        var queuesModel = writeFile("queues.semantifyr", queues("test", "capacity"));
        var patterns = writeFile("patterns.semantifyr", PATTERNS);
        initialize();
        open(queuesModel, queues("test", "capacity"));
        open(patterns, PATTERNS);
        assertThat(errorsOf(patterns)).isEmpty();

        var renamed = queues("test", "size");
        languageServer.didChange(new DidChangeTextDocumentParams(
                new VersionedTextDocumentIdentifier(queuesModel, 2),
                List.of(new TextDocumentContentChangeEvent(renamed))));

        assertThat(errorsOf(patterns)).containsExactly(Diagnostic.LINKING_DIAGNOSTIC + "@3");
    }

    @Test
    void aFeatureAPatternNamesThroughAnImportIsRelinkedWhenItsClassChangesInAnotherPackage() {
        var queuesModel = writeFile("queues.semantifyr", queues("test::queues", "capacity"));
        var patterns = writeFile("patterns.semantifyr", IMPORTING_PATTERNS);
        initialize();
        open(queuesModel, queues("test::queues", "capacity"));
        open(patterns, IMPORTING_PATTERNS);
        assertThat(errorsOf(patterns)).isEmpty();

        var renamed = queues("test::queues", "size");
        languageServer.didChange(new DidChangeTextDocumentParams(
                new VersionedTextDocumentIdentifier(queuesModel, 2),
                List.of(new TextDocumentContentChangeEvent(renamed))));

        assertThat(errorsOf(patterns)).containsExactly(Diagnostic.LINKING_DIAGNOSTIC + "@5");
    }

    private List<String> errorsOf(String uri) {
        return getDiagnostics().getOrDefault(uri, List.of()).stream()
                .filter(diagnostic -> {
                    return diagnostic.getSeverity() == DiagnosticSeverity.Error;
                })
                .map(diagnostic -> {
                    return diagnostic.getCode().getLeft() + "@"
                            + diagnostic.getRange().getStart().getLine();
                })
                .toList();
    }

    private static String queues(String packageName, String capacityName) {
        return """
                package %s

                class Queue {
                    refers %s: int = 2
                }
                """.formatted(packageName, capacityName);
    }
}
