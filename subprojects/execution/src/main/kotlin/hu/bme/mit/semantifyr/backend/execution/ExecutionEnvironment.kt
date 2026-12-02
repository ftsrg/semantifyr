/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.execution

import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import java.util.concurrent.ConcurrentHashMap

typealias ExecutorFactory<T> = () -> T

class ExecutorKey<out T : BackendExecutor>(
    val name: String,
    val unavailableHints: List<String> = emptyList(),
    val default: ExecutorFactory<T>,
) {
    override fun toString(): String {
        return "ExecutorKey($name)"
    }
}

class ExecutionEnvironment private constructor(
    private val factories: Map<ExecutorKey<*>, ExecutorFactory<BackendExecutor>>,
) {

    private val executors = ConcurrentHashMap<ExecutorKey<*>, BackendExecutor>()

    private val reports = ConcurrentHashMap<ExecutorKey<*>, Lazy<AvailabilityReport>>()

    private val logger by loggerFactory()

    operator fun <T : BackendExecutor> get(key: ExecutorKey<T>): T {
        @Suppress("UNCHECKED_CAST")
        return executors.computeIfAbsent(key) {
            (factories[key] ?: key.default).invoke()
        } as T
    }

    fun availability(key: ExecutorKey<*>): AvailabilityReport {
        return reports.computeIfAbsent(key) {
            lazy {
                probe(key)
            }
        }.value
    }

    private fun probe(key: ExecutorKey<*>): AvailabilityReport {
        val report = probeExecutor(key)
        if (report is AvailabilityReport.Unavailable) {
            logger.info { "${report.reason}, so ${key.name} is skipped." }
        }
        return report
    }

    private fun probeExecutor(key: ExecutorKey<*>): AvailabilityReport {
        val report = try {
            get(key).availability()
        } catch (exception: Exception) {
            AvailabilityReport.Unavailable("${key.name} could not be started (${exception.message ?: exception::class.simpleName})")
        }
        if (report is AvailabilityReport.Unavailable) {
            return AvailabilityReport.Unavailable(report.reason, key.unavailableHints)
        }
        return report
    }

    class Builder {
        private val factories = mutableMapOf<ExecutorKey<*>, ExecutorFactory<BackendExecutor>>()

        fun <T : BackendExecutor> put(
            key: ExecutorKey<T>,
            factory: ExecutorFactory<T>,
        ): Builder {
            factories[key] = factory
            return this
        }

        fun build(): ExecutionEnvironment {
            return ExecutionEnvironment(factories.toMap())
        }
    }

    companion object {
        @JvmStatic
        val Empty = ExecutionEnvironment(emptyMap())

        @JvmStatic
        fun builder(): Builder {
            return Builder()
        }
    }
}
