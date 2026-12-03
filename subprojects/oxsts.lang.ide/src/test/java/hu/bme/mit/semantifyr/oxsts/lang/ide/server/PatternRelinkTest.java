/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server;

import static org.assertj.core.api.Assertions.assertThat;

import hu.bme.mit.semantifyr.oxsts.lang.ide.OxstsLanguageServerTest;
import java.util.List;
import org.eclipse.lsp4j.Diagnostic;
import org.eclipse.lsp4j.DiagnosticSeverity;
import org.eclipse.lsp4j.DidChangeTextDocumentParams;
import org.eclipse.lsp4j.TextDocumentContentChangeEvent;
import org.eclipse.lsp4j.VersionedTextDocumentIdentifier;
import org.junit.jupiter.api.Test;

public class PatternRelinkTest extends OxstsLanguageServerTest {

    private static final String QUEUES = """
            package test

            class Queue {
                refers capacity: int = 2
            }
            """;

    private static final String PATTERNS = """
            package test

            pred small(queue: Anything) {
                capacity(queue) < 3
            }
            """;

    @Test
    void aFeatureAPatternNamesBySimpleNameIsRelinkedWhenItsClassChangesInAnotherFile() {
        var queues = writeFile("queues.semantifyr", QUEUES);
        var patterns = writeFile("patterns.semantifyr", PATTERNS);
        initialize();
        open(queues, QUEUES);
        open(patterns, PATTERNS);
        assertThat(errorsOf(patterns)).isEmpty();

        var renamed = QUEUES.replace("capacity", "size");
        languageServer.didChange(new DidChangeTextDocumentParams(
                new VersionedTextDocumentIdentifier(queues, 2), List.of(new TextDocumentContentChangeEvent(renamed))));

        assertThat(errorsOf(patterns)).isNotEmpty();
    }

    private List<Diagnostic> errorsOf(String uri) {
        return getDiagnostics().getOrDefault(uri, List.of()).stream()
                .filter(diagnostic -> {
                    return diagnostic.getSeverity() == DiagnosticSeverity.Error;
                })
                .toList();
    }
}
