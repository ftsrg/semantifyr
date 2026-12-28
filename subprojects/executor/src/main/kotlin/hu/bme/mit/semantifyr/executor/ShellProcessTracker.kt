/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.utils.process.ContainedProcess
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read

object ShellProcessTracker {

    private val logger by loggerFactory()
    private val processes = ConcurrentHashMap.newKeySet<ContainedProcess>()
    private val starting = ReentrantReadWriteLock()

    init {
        Runtime.getRuntime().addShutdownHook(
            Thread({ killAll() }, "semantifyr-shell-killer"),
        )
    }

    fun start(start: () -> ContainedProcess): ContainedProcess {
        return starting.read {
            start().also {
                processes += it
            }
        }
    }

    fun untrack(process: ContainedProcess) {
        processes -= process
    }

    private fun killAll() {
        // never released, so that nothing is started until the program has ended
        starting.writeLock().lock()
        val snapshot = processes.toList()
        if (snapshot.isEmpty()) {
            return
        }

        logger.info("Shutdown: destroying ${snapshot.size} still-running child process tree(s)")

        for (process in snapshot) {
            process.destroy()
        }
    }
}
