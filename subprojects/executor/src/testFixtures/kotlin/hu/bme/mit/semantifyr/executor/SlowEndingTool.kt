/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.file.Path

class SlowEndingTool {
    val started = CompletableDeferred<Unit>()
    val released = CompletableDeferred<Unit>()

    @Volatile
    var hasEnded = false

    suspend fun run(): Nothing {
        runTool {
            started.complete(Unit)
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) {
                    released.await()
                }
                hasEnded = true
            }
        }
    }
}

suspend fun RunningTools.abandon(tool: SlowEndingTool, directory: Path) {
    withGate(directory) { gate ->
        coroutineScope {
            val run = launch {
                gate.withPermit {
                    tool.run()
                }
            }
            tool.started.await()
            run.cancel(AbandonedException())
        }
    }
}
