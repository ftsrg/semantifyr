/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Timeout
import kotlin.io.path.Path
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@Timeout(60)
class RunningToolsTest {

    private val directory = Path("cases", "first")

    private suspend fun assertWaitsFor(tool: SlowEndingTool, waiting: Job) {
        val ended = withTimeoutOrNull(100.milliseconds) {
            waiting.join()
        }
        assertThat(ended).describedAs("the tool still runs").isNull()
        tool.released.complete(Unit)
        waiting.join()
        assertThat(tool.hasEnded).isTrue
    }

    @Test
    suspend fun `the permit of an abandoned run stays taken for the next verification until its tool has ended`() = coroutineScope {
        val runningTools = RunningTools(maxConcurrency = 1)
        val tool = SlowEndingTool()

        runningTools.abandon(tool, directory)

        val next = launch {
            runningTools.withGate(Path("cases", "second")) { gate ->
                gate.withPermit {
                }
            }
        }
        assertWaitsFor(tool, next)
    }

    @Test
    suspend fun `a run cancelled without an answer waits for its tool`() = coroutineScope {
        val tool = SlowEndingTool()
        val run = launch {
            LimitedConcurrencyGate(1).withPermit {
                tool.run()
            }
        }
        tool.started.await()

        val cancelled = launch {
            run.cancelAndJoin()
        }

        assertWaitsFor(tool, cancelled)
    }

    @Test
    suspend fun `closing waits for the tool of an abandoned run`() = coroutineScope {
        val runningTools = RunningTools()
        val tool = SlowEndingTool()
        runningTools.abandon(tool, directory)

        val closing = launch(Dispatchers.IO) {
            runningTools.close()
        }

        assertWaitsFor(tool, closing)
    }

    @Test
    suspend fun `a directory waits for the tools ending in it and below it, and for no others`() = coroutineScope {
        val runningTools = RunningTools()
        val below = SlowEndingTool()
        val beside = SlowEndingTool()
        runningTools.abandon(below, directory.resolve("validation"))
        runningTools.abandon(beside, Path("cases", "second"))

        val end = launch {
            runningTools.awaitEnding(directory)
        }

        assertWaitsFor(below, end)
        assertThat(beside.hasEnded).isFalse
        beside.released.complete(Unit)
        runningTools.close()
    }

    @Test
    suspend fun `verifications side by side do not share their slots`() = coroutineScope {
        val runningTools = RunningTools(maxConcurrency = 1)

        val both = launch {
            runningTools.withGate(directory) { first ->
                first.withPermit {
                    runningTools.withGate(Path("cases", "second")) { second ->
                        second.withPermit {
                        }
                    }
                }
            }
        }

        withTimeout(10.seconds) {
            both.join()
        }
    }
}
