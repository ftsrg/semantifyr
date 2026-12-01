/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

private val treeExitTimeout = 2.seconds

fun Process.destroyTree() {
    val ended = mutableSetOf<ProcessHandle>()
    var round = listOf(toHandle())
    while (round.isNotEmpty()) {
        val tree = withDescendants(round)
        tree.forEach {
            it.destroy()
        }
        if (!awaitExit(tree, treeExitTimeout)) {
            // a process that ignored the polite destroy may have spawned since the snapshot
            val remaining = withDescendants(
                tree.filter {
                    it.isAlive
                },
            )
            remaining.forEach {
                it.destroyForcibly()
            }
            awaitExit(remaining, treeExitTimeout)
            tree += remaining
        }
        ended += tree
        round = tree.flatMap {
            lateChildren(it)
        }.filter {
            it !in ended
        }.distinct()
    }
}

private fun withDescendants(roots: List<ProcessHandle>): MutableSet<ProcessHandle> {
    val tree = linkedSetOf<ProcessHandle>()
    for (root in roots) {
        tree += root
        if (root.isAlive) {
            tree += root.descendants().toList()
        }
    }
    return tree
}

// Windows keeps a dead process's pid as its children's parent, so a child spawned after the snapshot is found once its parent is dead; POSIX reparents it
private fun lateChildren(parent: ProcessHandle): List<ProcessHandle> {
    if (parent.isAlive) {
        return emptyList()
    }
    val children = parent.children().toList()
    val pidReused = ProcessHandle.of(parent.pid()).isPresent
    if (pidReused) {
        return emptyList()
    }
    return children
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
