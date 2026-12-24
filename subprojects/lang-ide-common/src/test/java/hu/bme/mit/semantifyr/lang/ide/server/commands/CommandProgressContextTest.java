/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import hu.bme.mit.semantifyr.lang.ide.server.concurrent.WorkManager;
import java.util.concurrent.CancellationException;
import org.eclipse.lsp4j.ProgressParams;
import org.eclipse.lsp4j.WorkDoneProgressCancelParams;
import org.eclipse.lsp4j.WorkDoneProgressCreateParams;
import org.eclipse.lsp4j.WorkDoneProgressReport;
import org.eclipse.lsp4j.jsonrpc.json.MessageJsonHandler;
import org.eclipse.lsp4j.jsonrpc.messages.NotificationMessage;
import org.eclipse.lsp4j.jsonrpc.services.ServiceEndpoints;
import org.eclipse.lsp4j.services.LanguageClient;
import org.eclipse.lsp4j.services.LanguageServer;
import org.eclipse.xtext.util.CancelIndicator;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class CommandProgressContextTest {

    @Test
    void aProgressCancelTheClientSendsStopsEveryLaterCheckOfTheCommand() {
        var client = mock(LanguageClient.class);
        var workManager = new WorkManager();
        workManager.initialize(client);
        var progressContext = new CommandProgressContext(workManager, CancelIndicator.NullImpl);
        progressContext.begin("Validating witness", "Initializing");
        var created = ArgumentCaptor.forClass(WorkDoneProgressCreateParams.class);
        verify(client).createProgress(created.capture());
        var token = created.getValue().getToken().getLeft();
        var jsonHandler = new MessageJsonHandler(ServiceEndpoints.getSupportedMethods(LanguageServer.class));
        var cancel = (NotificationMessage) jsonHandler.parseMessage("""
                {"jsonrpc": "2.0", "method": "window/workDoneProgress/cancel", "params": {"token": "%s"}}
                """.formatted(token));

        workManager.cancelProgress((WorkDoneProgressCancelParams) cancel.getParams());

        assertThatThrownBy(progressContext::checkIsCancelled).isInstanceOf(CancellationException.class);
        assertThatThrownBy(progressContext::checkIsCancelled).isInstanceOf(CancellationException.class);
    }

    @Test
    void aCancelTheCallerSignalsStopsTheCommandWithoutAnyProgressCancel() {
        var cancelIndicator = mock(CancelIndicator.class);
        when(cancelIndicator.isCanceled()).thenReturn(true);
        var progressContext = new CommandProgressContext(new WorkManager(), cancelIndicator);

        assertThatThrownBy(progressContext::checkIsCancelled).isInstanceOf(CancellationException.class);
    }

    @Test
    void progressIsReportedOnTheTokenTheContextBegan() {
        var client = mock(LanguageClient.class);
        var workManager = new WorkManager();
        workManager.initialize(client);
        var progressContext = new CommandProgressContext(workManager, CancelIndicator.NullImpl);
        progressContext.begin("Verifying", "Starting");

        progressContext.reportProgress("Compiling");

        var created = ArgumentCaptor.forClass(WorkDoneProgressCreateParams.class);
        verify(client).createProgress(created.capture());
        var notified = ArgumentCaptor.forClass(ProgressParams.class);
        verify(client, times(2)).notifyProgress(notified.capture());
        var report = notified.getAllValues().get(1);
        assertThat(report.getToken()).isEqualTo(created.getValue().getToken());
        assertThat(((WorkDoneProgressReport) report.getValue().getLeft()).getMessage())
                .isEqualTo("Compiling");
    }

    @Test
    void everyContextReportsOnAProgressTokenOfItsOwn() {
        var client = mock(LanguageClient.class);
        var workManager = new WorkManager();
        workManager.initialize(client);

        new CommandProgressContext(workManager, CancelIndicator.NullImpl).begin("First", "Starting");
        new CommandProgressContext(workManager, CancelIndicator.NullImpl).begin("Second", "Starting");

        var created = ArgumentCaptor.forClass(WorkDoneProgressCreateParams.class);
        verify(client, times(2)).createProgress(created.capture());
        assertThat(created.getAllValues().get(0).getToken())
                .isNotEqualTo(created.getAllValues().get(1).getToken());
    }
}
