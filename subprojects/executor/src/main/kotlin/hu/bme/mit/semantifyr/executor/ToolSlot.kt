/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.AbstractCoroutineContextElement
import kotlin.coroutines.CoroutineContext

class AbandonedException : CancellationException("Another run has the answer")

class ToolSlot(
    val tools: Job,
) : AbstractCoroutineContextElement(ToolSlot) {
    companion object Key : CoroutineContext.Key<ToolSlot>
}

// a run that is abandoned leaves its tool to end in the slot, and a run cancelled for any other reason waits for its tool
suspend fun <T> runTool(block: suspend CoroutineScope.() -> T): T {
    val context = currentCoroutineContext()
    context.ensureActive()
    val slot = context[ToolSlot] ?: return coroutineScope(block)
    val tool = CoroutineScope(context + slot.tools + Dispatchers.IO).async(block = block)
    try {
        return tool.await()
    } catch (cancellation: CancellationException) {
        tool.cancel(cancellation)
        if (cancellation !is AbandonedException) {
            withContext(NonCancellable) {
                tool.join()
            }
        }
        throw cancellation
    }
}
