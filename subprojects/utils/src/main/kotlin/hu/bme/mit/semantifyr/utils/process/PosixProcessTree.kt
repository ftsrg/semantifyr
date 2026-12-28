/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

import java.lang.foreign.FunctionDescriptor
import java.lang.foreign.Linker
import java.lang.foreign.ValueLayout.JAVA_INT
import java.lang.invoke.MethodHandle
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class PosixProcessTree(command: List<String>, configure: ProcessBuilder.() -> Unit) : ContainedProcess {

    override val process: Process = ProcessBuilder(command).apply(configure).start()

    // a second caller waits for the first, since a dead root no longer leads to what is still ending
    @Synchronized
    override fun destroy() {
        val tree = stopTree()
        tree.forEach {
            it.destroy()
        }
        tree.forEach {
            kill.invokeWithArguments(it.pid().toInt(), SIGCONT)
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

    // a stopped process starts no child that the listing of its descendants would miss
    private fun stopTree(): Set<ProcessHandle> {
        val stopped = linkedSetOf<ProcessHandle>()
        while (true) {
            val running = withDescendants(listOf(process.toHandle())).filter {
                it.isAlive && it !in stopped
            }
            if (running.isEmpty()) {
                return stopped
            }
            running.forEach {
                kill.invokeWithArguments(it.pid().toInt(), SIGSTOP)
            }
            stopped += running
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

        val isMac = System.getProperty("os.name").lowercase().contains("mac")
        val SIGSTOP = if (isMac) {
            17
        } else {
            19
        }
        val SIGCONT = if (isMac) {
            19
        } else {
            18
        }

        val kill: MethodHandle = Linker.nativeLinker().downcallHandle(
            Linker.nativeLinker().defaultLookup().find("kill").orElseThrow(),
            FunctionDescriptor.of(JAVA_INT, JAVA_INT, JAVA_INT),
        )
    }
}
