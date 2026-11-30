/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.commands;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.google.gson.JsonParser;
import com.google.inject.AbstractModule;
import com.google.inject.Guice;
import hu.bme.mit.semantifyr.lang.ide.server.concurrent.WorkManager;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import kotlinx.coroutines.DelayKt;
import org.eclipse.lsp4j.ExecuteCommandParams;
import org.eclipse.lsp4j.ProgressParams;
import org.eclipse.lsp4j.WorkDoneProgressEnd;
import org.eclipse.lsp4j.services.LanguageClient;
import org.eclipse.xtext.ide.server.ILanguageServerAccess;
import org.eclipse.xtext.resource.EObjectAtOffsetHelper;
import org.eclipse.xtext.resource.IResourceServiceProvider;
import org.eclipse.xtext.util.CancelIndicator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AbstractCommandHandlerTest {

    private record Request(String name, Duration timeout) {}

    private static class RecordingHandler extends AbstractCommandHandler<Request, String> {

        Request resolvedRequest;
        CancelIndicator resolvedWith;
        String executedArgument;
        RuntimeException failure;

        @Override
        public String getId() {
            return "test.command";
        }

        @Override
        public String getTitle() {
            return "Test command";
        }

        @Override
        public List<Object> serializeArguments(String arguments) {
            return List.of(arguments);
        }

        @Override
        protected Class<Request> getRequestType() {
            return Request.class;
        }

        @Override
        protected String resolveArgument(
                Request request, ILanguageServerAccess access, CancelIndicator cancelIndicator) {
            resolvedRequest = request;
            resolvedWith = cancelIndicator;
            return request.name();
        }

        @Override
        protected Object execute(String argument, ILanguageServerAccess access, CommandProgressContext context) {
            executedArgument = argument;
            context.begin("Testing", "Starting");
            if (failure != null) {
                throw failure;
            }
            return "result of " + argument;
        }
    }

    private final LanguageClient client = mock(LanguageClient.class);

    private final ExecutorService executorService = Executors.newCachedThreadPool();

    private final RecordingHandler handler = createHandler();

    @AfterEach
    void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    void theArgumentIsReadThroughTheSharedGsonResolvedAndExecuted() {
        var cancelIndicator = mock(CancelIndicator.class);

        var result = handler.execute(commandWith("""
                {"name": "lamp", "timeout": "PT30S"}
                """), mock(ILanguageServerAccess.class), cancelIndicator);

        assertThat(handler.resolvedRequest).isEqualTo(new Request("lamp", Duration.ofSeconds(30)));
        assertThat(handler.resolvedWith).isSameAs(cancelIndicator);
        assertThat(handler.executedArgument).isEqualTo("lamp");
        assertThat(result).isEqualTo("result of lamp");
    }

    @Test
    void theProgressOfTheCommandEndsWhenTheCommandDoes() {
        handler.execute(commandWith("""
                {"name": "lamp"}
                """), mock(ILanguageServerAccess.class), CancelIndicator.NullImpl);

        assertThat(progressEnds()).isEqualTo(1L);
    }

    @Test
    void theProgressOfTheCommandEndsWhenTheCommandFails() {
        handler.failure = new IllegalStateException("verification failed");

        assertThatThrownBy(() ->
                        handler.execute(commandWith("""
                        {"name": "lamp"}
                        """), mock(ILanguageServerAccess.class), CancelIndicator.NullImpl))
                .isSameAs(handler.failure);
        assertThat(progressEnds()).isEqualTo(1L);
    }

    @Test
    void aCommandOfAnotherIdIsRefusedBeforeAnythingIsRead() {
        var params = new ExecuteCommandParams("other.command", List.of(JsonParser.parseString("{}")));

        assertThatThrownBy(() -> handler.execute(params, mock(ILanguageServerAccess.class), CancelIndicator.NullImpl))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(handler.resolvedRequest).isNull();
    }

    @Test
    void anInterruptedWaitBecomesACancellationAndKeepsTheInterrupt() throws Exception {
        var waiting = new CountDownLatch(1);

        var command = executorService.submit(() -> {
            try {
                AbstractCommandHandler.runBlocking(continuation -> {
                    waiting.countDown();
                    return DelayKt.delay(Long.MAX_VALUE, continuation);
                });
            } catch (CancellationException exception) {
                return Thread.currentThread().isInterrupted();
            }
            return false;
        });
        assertThat(waiting.await(10, TimeUnit.SECONDS)).isTrue();
        executorService.shutdownNow();

        assertThat(command.get(10, TimeUnit.SECONDS)).isTrue();
    }

    private RecordingHandler createHandler() {
        var workManager = new WorkManager();
        workManager.initialize(client);
        var injector = Guice.createInjector(new AbstractModule() {
            @Override
            protected void configure() {
                bind(WorkManager.class).toInstance(workManager);
                bind(ExecutorService.class).toInstance(executorService);
                bind(EObjectAtOffsetHelper.class).toProvider(() -> mock(EObjectAtOffsetHelper.class));
                bind(IResourceServiceProvider.Registry.class).toInstance(mock(IResourceServiceProvider.Registry.class));
            }
        });
        return injector.getInstance(RecordingHandler.class);
    }

    private ExecuteCommandParams commandWith(String requestJson) {
        return new ExecuteCommandParams("test.command", List.of(JsonParser.parseString(requestJson)));
    }

    private long progressEnds() {
        var captor = ArgumentCaptor.forClass(ProgressParams.class);
        verify(client, atLeastOnce()).notifyProgress(captor.capture());
        return captor.getAllValues().stream()
                .filter(progress -> progress.getValue().getLeft() instanceof WorkDoneProgressEnd)
                .count();
    }
}
