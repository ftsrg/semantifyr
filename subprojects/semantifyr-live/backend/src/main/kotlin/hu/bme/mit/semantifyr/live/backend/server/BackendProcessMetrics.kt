/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.server

import hu.bme.mit.semantifyr.portfolios.Backends
import io.micrometer.core.instrument.Gauge
import io.micrometer.core.instrument.MeterRegistry
import io.micrometer.core.instrument.binder.MeterBinder
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.name
import kotlin.jvm.optionals.getOrDefault

internal const val OTHER = "other"

private val backends = Backends.all.map {
    it.id
} + OTHER

internal fun backendOf(
    commandLine: String,
    command: String,
    arguments: List<String>,
): String {
    // Theta's launcher execs a JVM, whose command line names the launcher
    if (Backends.Theta.binary in commandLine) {
        return Backends.Theta.id
    }
    val names = (listOf(command) + arguments.take(1)).map {
        Path.of(it).name
    }
    return Backends.all.firstOrNull {
        it.binary in names
    }?.id ?: OTHER
}

class BackendProcessMetrics : MeterBinder {

    override fun bindTo(registry: MeterRegistry) {
        for (backend in backends) {
            Gauge.builder("semantifyr.live.backend.processes") {
                processesOf(backend).size
            }.tag("backend", backend).register(registry)
            Gauge.builder("semantifyr.live.backend.memory.resident") {
                processesOf(backend).sumOf {
                    residentBytes(it)
                }
            }.tag("backend", backend).baseUnit("bytes").register(registry)
        }
    }

    private fun processesOf(backend: String): List<ProcessHandle> {
        return ProcessHandle.current().children().filter {
            backendOf(it) == backend
        }.toList().flatMap {
            listOf(it) + it.descendants().toList()
        }
    }

    private fun backendOf(process: ProcessHandle): String {
        val info = process.info()
        return backendOf(
            info.commandLine().getOrDefault(""),
            info.command().getOrDefault(""),
            info.arguments().getOrDefault(emptyArray()).toList(),
        )
    }

    private fun residentBytes(process: ProcessHandle): Long {
        val status = Path.of("/proc", process.pid().toString(), "status")
        val residentLine = try {
            Files.readAllLines(status).firstOrNull {
                it.startsWith("VmRSS:")
            }
        } catch (_: IOException) {
            null
        } ?: return 0
        return residentLine.split(Regex("\\s+"))[1].toLong() * 1024
    }
}
