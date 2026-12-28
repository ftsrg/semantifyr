/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue

class RunningTools(
    private val maxConcurrency: Int = Runtime.getRuntime().availableProcessors(),
) : AutoCloseable {

    private val tools = SupervisorJob()
    private val endingDirectories = ConcurrentHashMap<Job, Path>()

    // verifications side by side have permits of their own, and one that follows another gets the permits its tools still hold
    private val unusedPermits = ConcurrentLinkedQueue<Semaphore>()

    suspend fun <T> withGate(directory: Path, block: suspend (ConcurrencyGate) -> T): T {
        val caseTools = SupervisorJob(tools)
        val permits = unusedPermits.poll() ?: Semaphore(maxConcurrency)
        try {
            return block(LimitedConcurrencyGate(maxConcurrency, permits, caseTools))
        } finally {
            unusedPermits.add(permits)
            endingDirectories[caseTools] = directory.toAbsolutePath().normalize()
            caseTools.invokeOnCompletion {
                endingDirectories.remove(caseTools)
            }
            caseTools.complete()
        }
    }

    // to be called before a directory is deleted, for the tools its verifications left ending
    suspend fun awaitEnding(directory: Path) {
        val deleted = directory.toAbsolutePath().normalize()
        endingDirectories.filterValues {
            it.startsWith(deleted)
        }.keys.joinAll()
    }

    override fun close() {
        runBlocking {
            tools.children.toList().joinAll()
        }
    }
}
