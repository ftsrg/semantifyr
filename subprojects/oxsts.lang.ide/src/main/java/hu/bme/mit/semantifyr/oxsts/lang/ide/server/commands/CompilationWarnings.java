/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.ide.server.commands;

import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic;
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext;
import java.util.stream.Collectors;
import org.eclipse.lsp4j.MessageParams;
import org.eclipse.lsp4j.MessageType;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;

final class CompilationWarnings {

    private CompilationWarnings() {}

    static void show(FlattenedCompilationContext compilation, ILanguageServerAccess access) {
        var warnings = compilation.getWarnings();
        if (warnings.isEmpty()) {
            return;
        }
        var text = warnings.stream().map(LocatedDiagnostic::getText).collect(Collectors.joining("\n"));
        access.getLanguageClient().showMessage(new MessageParams(MessageType.Warning, text));
    }
}
