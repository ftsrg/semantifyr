/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class PosixProcessTree(command: List<String>, configure: ProcessBuilder.() -> Unit) : ContainedProcess {

    override val process: Process = ProcessBuilder(command).apply(configure).start()

    // a second caller waits for the first, since a dead root no longer leads to what is still ending
    @Synchronized
    override fun destroy() {
        val tree = withDescendants(listOf(process.toHandle()))
        tree.forEach {
            it.destroy()
        }
        if (!awaitExit(tree, treeExitTimeout)) {
            val remaining = withDescendants(
                tree.filter {
                    it.isAlive
                },
            )
            remaining.forEach {
                it.destroyForcibly()
            }
            awaitExit(remaining, treeExitTimeout)
        }
    }

    private fun withDescendants(roots: List<ProcessHandle>): Set<ProcessHandle> {
        val tree = linkedSetOf<ProcessHandle>()
        for (root in roots) {
            tree += root
            if (root.isAlive) {
                tree += root.descendants().toList()
            }
        }
        return tree
    }

    private fun awaitExit(processes: Collection<ProcessHandle>, timeout: Duration): Boolean {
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
