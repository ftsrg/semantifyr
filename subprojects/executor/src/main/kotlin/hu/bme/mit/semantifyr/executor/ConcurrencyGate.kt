/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext

interface ConcurrencyGate {
    val slots: Int

    suspend fun <T> withPermit(block: suspend () -> T): T
}

class LimitedConcurrencyGate(
    maxConcurrency: Int,
    private val permits: Semaphore = Semaphore(maxConcurrency),
    private val tools: Job? = null,
) : ConcurrencyGate {

    override val slots = maxConcurrency

    // the permit is free again once the block's tools are gone, which can be after the block has ended
    override suspend fun <T> withPermit(block: suspend () -> T): T {
        permits.acquire()
        val slotTools = SupervisorJob(tools)
        slotTools.invokeOnCompletion {
            permits.release()
        }
        try {
            return withContext(ToolSlot(slotTools)) {
                block()
            }
        } finally {
            slotTools.complete()
        }
    }
}
