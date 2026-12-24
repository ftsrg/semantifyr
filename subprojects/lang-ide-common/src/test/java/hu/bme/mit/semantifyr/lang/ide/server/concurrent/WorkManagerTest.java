/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.concurrent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.concurrent.CancellationException;
import org.eclipse.lsp4j.ProgressParams;
import org.eclipse.lsp4j.WorkDoneProgressBegin;
import org.eclipse.lsp4j.WorkDoneProgressCancelParams;
import org.eclipse.lsp4j.WorkDoneProgressCreateParams;
import org.eclipse.lsp4j.WorkDoneProgressEnd;
import org.eclipse.lsp4j.WorkDoneProgressReport;
import org.eclipse.lsp4j.jsonrpc.messages.Either;
import org.eclipse.lsp4j.services.LanguageClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class WorkManagerTest {

    private static final Either<String, Integer> TOKEN = Either.forLeft("work");

    private final LanguageClient client = mock(LanguageClient.class);

    private final WorkManager workManager = new WorkManager();

    @BeforeEach
    void setUp() {
        workManager.initialize(client);
    }

    @Test
    void beginningWorkCreatesTheProgressAndAnnouncesACancellableOne() {
        workManager.beginWork(TOKEN, "Verifying", "Starting");

        verify(client).createProgress(any(WorkDoneProgressCreateParams.class));
        var begin =
                (WorkDoneProgressBegin) notifications(1).getFirst().getValue().getLeft();
        assertThat(begin.getTitle()).isEqualTo("Verifying");
        assertThat(begin.getMessage()).isEqualTo("Starting");
        assertThat(begin.getCancellable()).isTrue();
    }

    @Test
    void progressIsReportedOnTheTokenOfTheWork() {
        workManager.reportProgressOnWork(TOKEN, "Verifying");

        var notification = notifications(1).getFirst();
        assertThat(notification.getToken()).isEqualTo(TOKEN);
        assertThat(((WorkDoneProgressReport) notification.getValue().getLeft()).getMessage())
                .isEqualTo("Verifying");
    }

    @Test
    void endingWorkAnnouncesTheEnd() {
        workManager.beginWork(TOKEN, "Verifying", "Starting");
        workManager.endWork(TOKEN);

        assertThat(notifications(2).get(1).getValue().getLeft()).isInstanceOf(WorkDoneProgressEnd.class);
    }

    @Test
    void endingWorkThatNeverBeganAnnouncesNothing() {
        workManager.endWork(TOKEN);

        verify(client, never()).notifyProgress(any());
    }

    @Test
    void aCancelReachesOnlyTheWorkItNames() {
        var other = Either.<String, Integer>forLeft("other");
        workManager.beginWork(TOKEN, "Verifying", "Starting");
        workManager.beginWork(other, "Verifying", "Starting");

        workManager.cancelProgress(new WorkDoneProgressCancelParams(other));

        assertThatCode(() -> workManager.checkCanceled(TOKEN)).doesNotThrowAnyException();
        assertThatThrownBy(() -> workManager.checkCanceled(other)).isInstanceOf(CancellationException.class);
    }

    @Test
    void aCancelOfWorkThatEndedOrNeverBeganChangesNothing() {
        workManager.beginWork(TOKEN, "Verifying", "Starting");
        workManager.endWork(TOKEN);

        assertThatCode(() -> workManager.cancelProgress(new WorkDoneProgressCancelParams(TOKEN)))
                .doesNotThrowAnyException();
        assertThatCode(() -> workManager.checkCanceled(TOKEN)).doesNotThrowAnyException();
    }

    private List<ProgressParams> notifications(int expectedCount) {
        var captor = ArgumentCaptor.forClass(ProgressParams.class);
        verify(client, times(expectedCount)).notifyProgress(captor.capture());
        return captor.getAllValues();
    }
}
