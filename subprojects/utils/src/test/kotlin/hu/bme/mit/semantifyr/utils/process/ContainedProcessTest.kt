/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.utils.process

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.DisabledOnOs
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.concurrent.thread
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class ContainedProcessTest {

    @TempDir
    lateinit var temporaryDirectory: File

    private fun script(name: String, body: String): String {
        return temporaryDirectory.resolve(name).apply {
            writeText("#!/bin/bash\n$body\n")
            setExecutable(true)
        }.absolutePath
    }

    private fun liveProcessesWithArgument(argument: String): List<ProcessHandle> {
        return ProcessHandle.allProcesses().filter {
            it.isAlive && it.info().arguments().orElse(emptyArray()).contains(argument)
        }.toList()
    }

    private fun awaitTrue(description: String, condition: () -> Boolean) {
        val deadline = TimeSource.Monotonic.markNow() + 10.seconds
        while (!condition()) {
            check(!deadline.hasPassedNow()) {
                "Timed out waiting until $description"
            }
            Thread.sleep(10)
        }
    }

    private fun marker(): String {
        return "${3600 + Random.nextInt(1000)}.${Random.nextInt(1000)}"
    }

    @Test
    @EnabledOnOs(OS.WINDOWS, disabledReason = "start from a cmd that exits leaves a process without a live Windows parent, as a Cygwin exec does")
    fun `destroy ends a descendant whose parent has exited`() {
        val workingDirectory = temporaryDirectory.resolve("work").apply {
            mkdirs()
        }
        val script = temporaryDirectory.resolve("orphan.cmd").apply {
            writeText("@echo off\r\ncmd /c start \"\" /b ping -n 30 127.0.0.1\r\necho sleeping> sleeping.txt\r\nping -n 30 127.0.0.1 > nul\r\n")
        }
        val contained = ContainedProcess.start(listOf(script.absolutePath)) {
            directory(workingDirectory)
            redirectOutput(ProcessBuilder.Redirect.DISCARD)
            redirectError(ProcessBuilder.Redirect.DISCARD)
        }
        awaitTrue("the script is sleeping") {
            workingDirectory.resolve("sleeping.txt").exists()
        }

        contained.destroy()

        awaitTrue("no descendant holds the working directory") {
            workingDirectory.deleteRecursively()
            !workingDirectory.exists()
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "the scripts are shell scripts")
    fun `destroy ends a descendant that ignores the polite destroy`() {
        val marker = marker()
        val contained = ContainedProcess.start(listOf(script("stubborn.sh", "sh -c \"trap '' TERM; sleep \$1\""), marker)) {
            redirectOutput(ProcessBuilder.Redirect.DISCARD)
            redirectError(ProcessBuilder.Redirect.DISCARD)
        }
        try {
            awaitTrue("the descendant runs") {
                liveProcessesWithArgument(marker).isNotEmpty()
            }

            contained.destroy()

            assertThat(liveProcessesWithArgument(marker)).isEmpty()
        } finally {
            liveProcessesWithArgument(marker).forEach {
                it.destroyForcibly()
            }
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "the scripts are shell scripts")
    fun `a second destroy returns only once the first has ended the descendants`() {
        val marker = marker()
        val contained = ContainedProcess.start(listOf(script("stubborn.sh", "sh -c \"trap '' TERM; sleep \$1\""), marker)) {
            redirectOutput(ProcessBuilder.Redirect.DISCARD)
            redirectError(ProcessBuilder.Redirect.DISCARD)
        }
        try {
            awaitTrue("the descendant runs") {
                liveProcessesWithArgument(marker).size > 1
            }
            val first = thread {
                contained.destroy()
            }
            awaitTrue("the script is gone") {
                !contained.process.isAlive
            }

            contained.destroy()

            assertThat(liveProcessesWithArgument(marker)).isEmpty()
            first.join()
        } finally {
            liveProcessesWithArgument(marker).forEach {
                it.destroyForcibly()
            }
        }
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "the scripts are shell scripts")
    fun `destroy lets no descendant escape that starts at the same moment`() {
        val workingDirectory = temporaryDirectory.resolve("work").apply {
            mkdirs()
        }
        val script = script("starting.sh", "while true; do (sleep 0.005; kill -0 \$\$ || touch escaped.txt) & wait; done")

        repeat(50) {
            val contained = ContainedProcess.start(listOf(script)) {
                directory(workingDirectory)
                redirectOutput(ProcessBuilder.Redirect.DISCARD)
                redirectError(ProcessBuilder.Redirect.DISCARD)
            }
            Thread.sleep(20L + it % 10)
            contained.destroy()
        }

        Thread.sleep(200)
        assertThat(workingDirectory.resolve("escaped.txt")).doesNotExist()
    }

    @Test
    @DisabledOnOs(OS.WINDOWS, disabledReason = "the scripts are shell scripts")
    fun `destroy ends a descendant spawned after the destroy began`() {
        val marker = marker()
        val workingDirectory = temporaryDirectory.resolve("work").apply {
            mkdirs()
        }
        val contained = ContainedProcess.start(listOf(script("late.sh", "trap '' TERM\ntouch waiting.txt\nsleep 0.5\nsleep \"\$1\"\nexit 0"), marker)) {
            directory(workingDirectory)
            redirectOutput(ProcessBuilder.Redirect.DISCARD)
            redirectError(ProcessBuilder.Redirect.DISCARD)
        }
        try {
            awaitTrue("the script waits") {
                workingDirectory.resolve("waiting.txt").exists()
            }

            contained.destroy()

            assertThat(liveProcessesWithArgument(marker)).isEmpty()
        } finally {
            liveProcessesWithArgument(marker).forEach {
                it.destroyForcibly()
            }
        }
    }
}
