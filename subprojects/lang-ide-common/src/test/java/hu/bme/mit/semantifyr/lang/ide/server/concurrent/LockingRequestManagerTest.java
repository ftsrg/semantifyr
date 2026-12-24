/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.concurrent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.eclipse.xtext.service.OperationCanceledManager;
import org.eclipse.xtext.util.CancelIndicator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class LockingRequestManagerTest {

    private static final long TIMEOUT_SECONDS = 10;

    private final ExecutorService executorService = Executors.newCachedThreadPool();

    private final LockingRequestManager requestManager =
            new LockingRequestManager(executorService, new OperationCanceledManager());

    @AfterEach
    void tearDown() {
        executorService.shutdownNow();
    }

    @Test
    void readsRunAtTheSameTime() throws Exception {
        var bothStarted = new CountDownLatch(2);

        var first = requestManager.runRead(cancelIndicator -> {
            bothStarted.countDown();
            await(bothStarted);
            return "first";
        });
        var second = requestManager.runRead(cancelIndicator -> {
            bothStarted.countDown();
            await(bothStarted);
            return "second";
        });

        assertThat(first.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo("first");
        assertThat(second.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo("second");
    }

    @Test
    void aWriteWaitsForTheReadThatIsRunning() throws Exception {
        var events = new CopyOnWriteArrayList<String>();
        var readStarted = new CountDownLatch(1);
        var readMayEnd = new CountDownLatch(1);

        var read = requestManager.runRead(cancelIndicator -> {
            readStarted.countDown();
            await(readMayEnd);
            events.add("read ended");
            return null;
        });
        await(readStarted);
        var write = requestManager.runWrite(() -> null, (cancelIndicator, intermediate) -> {
            events.add("write started");
            return null;
        });
        readMayEnd.countDown();

        read.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        write.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(events).containsExactly("read ended", "write started");
    }

    @Test
    void theNonCancellableStepResultReachesTheCancellableStep() throws Exception {
        var write = requestManager.runWrite(() -> 20, (cancelIndicator, intermediate) -> intermediate + 1);

        assertThat(write.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo(21);
    }

    @Test
    void aNewerWriteCancelsTheOlderOneBeforeItsCancellableStep() throws Exception {
        var events = new CopyOnWriteArrayList<String>();
        var olderStarted = new CountDownLatch(1);
        var newerSubmitted = new CountDownLatch(1);

        var older = requestManager.runWrite(
                () -> {
                    olderStarted.countDown();
                    await(newerSubmitted);
                    return null;
                },
                (cancelIndicator, intermediate) -> {
                    events.add("older cancellable");
                    return "older";
                });
        await(olderStarted);
        var newer = requestManager.runWrite(() -> null, (cancelIndicator, intermediate) -> {
            events.add("newer cancellable");
            return "newer";
        });
        newerSubmitted.countDown();

        assertThat(newer.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo("newer");
        assertThat(older).isCancelled();
        assertThat(events).containsExactly("newer cancellable");
    }

    @Test
    void aCancelledFutureTellsTheRunningWorkThroughItsCancelIndicator() throws Exception {
        var started = new CountDownLatch(1);
        var cancelled = new CountDownLatch(1);
        var seenCancellation = new CompletableFuture<Boolean>();

        var read = requestManager.runRead(cancelIndicator -> {
            started.countDown();
            await(cancelled);
            seenCancellation.complete(cancelIndicator.isCanceled());
            return null;
        });
        await(started);
        read.cancel(true);
        cancelled.countDown();

        assertThat(seenCancellation.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue();
    }

    @Test
    void anExceptionOfTheWorkFailsItsFutureAndLeavesTheLocksUsable() throws Exception {
        var failing = requestManager.runRead(cancelIndicator -> {
            throw new IllegalStateException("read failed");
        });

        assertThatThrownBy(() -> failing.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(IllegalStateException.class);

        var failingWrite =
                requestManager.runWrite(() -> null, (CancelIndicator cancelIndicator, Object intermediate) -> {
                    throw new IllegalStateException("write failed");
                });

        assertThatThrownBy(() -> failingWrite.get(TIMEOUT_SECONDS, TimeUnit.SECONDS))
                .isInstanceOf(ExecutionException.class)
                .hasCauseInstanceOf(IllegalStateException.class);

        var next = requestManager.runWrite(() -> null, (cancelIndicator, intermediate) -> "usable");
        assertThat(next.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo("usable");
    }

    @Test
    void aWriteCanRunWhileAReadIsInBackgroundWork() throws Exception {
        var read = requestManager.runRead(cancelIndicator -> {
            return requestManager.performBackgroundWork(() -> {
                var write = requestManager.runWrite(() -> null, (writeCancelIndicator, intermediate) -> "written");
                return get(write);
            });
        });

        assertThat(read.get(TIMEOUT_SECONDS, TimeUnit.SECONDS)).isEqualTo("written");
    }

    @Test
    void aReadInBackgroundWorkHoldsItsReadLockAgainAfterwards() throws Exception {
        var events = new CopyOnWriteArrayList<String>();
        var backgroundWorkDone = new CountDownLatch(1);
        var writeMayStart = new CountDownLatch(1);

        var read = requestManager.runRead(cancelIndicator -> {
            requestManager.performBackgroundWork(() -> null);
            backgroundWorkDone.countDown();
            await(writeMayStart);
            events.add("read ended");
            return null;
        });
        await(backgroundWorkDone);
        var write = requestManager.runWrite(() -> null, (cancelIndicator, intermediate) -> {
            events.add("write started");
            return null;
        });
        writeMayStart.countDown();

        read.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        write.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        assertThat(events).containsExactly("read ended", "write started");
    }

    private static void await(CountDownLatch latch) {
        try {
            if (!latch.await(TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
                throw new IllegalStateException("The latch was not released in time");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(exception);
        }
    }

    private static <T> T get(CompletableFuture<T> future) {
        try {
            return future.get(TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (Exception exception) {
            throw new IllegalStateException(exception);
        }
    }
}
