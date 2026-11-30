/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.concurrent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.Test;

class CancelIndicatorTest {

    @Test
    void aCancelIndicatorFollowsItsFuture() {
        var future = new CompletableFuture<String>();
        var cancelIndicator = new CompletableFutureCancelIndicator(future);

        assertThat(cancelIndicator.isCanceled()).isFalse();
        assertThatCode(cancelIndicator::checkCanceled).doesNotThrowAnyException();

        future.cancel(true);

        assertThat(cancelIndicator.isCanceled()).isTrue();
        assertThatThrownBy(cancelIndicator::checkCanceled).isInstanceOf(CancellationException.class);
    }

    @Test
    void aSimpleCancelIndicatorStaysCancelledOnceCancelled() {
        var cancelIndicator = new SimpleCancelIndicator();

        assertThat(cancelIndicator.isCanceled()).isFalse();
        assertThatCode(cancelIndicator::checkCanceled).doesNotThrowAnyException();

        cancelIndicator.cancel();

        assertThat(cancelIndicator.isCanceled()).isTrue();
        assertThatThrownBy(cancelIndicator::checkCanceled).isInstanceOf(CancellationException.class);
    }
}
