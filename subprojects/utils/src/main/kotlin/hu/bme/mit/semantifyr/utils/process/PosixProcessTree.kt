/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal class PosixProcessTree(command: List<String>, configure: ProcessBuilder.() -> Unit) : ContainedProcess {

    override val process: Process = ProcessBuilder(command).apply(configure).start()

    override fun destroy() {
        val handle = process.toHandle()
        val descendants = handle.descendants().toList()
        handle.destroy()
        descendants.forEach {
            try {
                it.destroy()
            } catch (_: IllegalStateException) {
                it.destroyForcibly()
            }
        }
        val tree = listOf(handle) + descendants
        if (!awaitExit(tree, treeExitTimeout)) {
            tree.filter {
                it.isAlive
            }.forEach {
                it.destroyForcibly()
            }
            awaitExit(tree, treeExitTimeout)
        }
    }

    private fun awaitExit(processes: List<ProcessHandle>, timeout: Duration): Boolean {
        val deadline = TimeSource.Monotonic.markNow() + timeout
        while (
            processes.any {
                it.isAlive
            }
        ) {
            if (deadline.hasPassedNow()) {
                return false
            }
            Thread.sleep(10)
        }
        return true
    }

    private companion object {
        val treeExitTimeout = 2.seconds
    }
}
