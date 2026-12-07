/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

interface ContainedProcess {

    val process: Process

    fun destroy()

    companion object {

        private val isWindows = System.getProperty("os.name").lowercase().contains("windows")

        fun start(command: List<String>, configure: ProcessBuilder.() -> Unit): ContainedProcess {
            return if (isWindows) {
                WindowsJobProcess(command, configure)
            } else {
                PosixProcessTree(command, configure)
            }
        }
    }
}
