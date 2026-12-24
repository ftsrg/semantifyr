/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import kotlinx.serialization.KSerializer
import kotlinx.serialization.serializer
import java.lang.management.ManagementFactory
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.reflect.KClass
import kotlin.time.Duration

class BenchmarkEnvironment(
    val runexec: Runexec,
    private val directory: Path,
    private val output: RunOutput?,
) {
    private var repetitions = 0

    fun nextDirectory(): Path {
        repetitions += 1
        return directory.resolve("repetition-$repetitions").createDirectories()
    }

    fun written(run: BenchmarkRun<*>) {
        output?.write(run)
    }

    fun <R> inThisJvm(timeLimit: Duration? = null, call: (Measurement) -> R): Measured<R> {
        val loadBefore = LoadAverage.now()
        val measurement = Measurement(runexec, timeLimit, nextDirectory())
        try {
            val calls = measurement.calls(call(measurement))
            return Measured(HostState(loadBefore, LoadAverage.now()), timeLimit, null, calls, null)
        } catch (throwable: Throwable) {
            return Measured(HostState(loadBefore, LoadAverage.now()), timeLimit, null, emptyList(), measurement.failure(throwable))
        }
    }

    inline fun <reified I, reified R> freshJvm(
        run: KClass<out FreshJvmRun<R>>,
        input: I,
        timeLimit: Duration? = null,
    ): Measured<R> {
        return startFreshJvm(run.java.name, benchmarkJson.encodeToString(serializer<I>(), input), serializer<R>(), timeLimit)
    }

    fun <R> startFreshJvm(
        runClass: String,
        input: String,
        resultSerializer: KSerializer<R>,
        timeLimit: Duration?,
    ): Measured<R> {
        val directory = RepetitionDirectory(nextDirectory())
        val java = Path(System.getProperty("java.home"), "bin", "java").toString()
        val arguments = listOf(
            "-cp",
            System.getProperty("java.class.path"),
            FreshJvm::class.java.name,
            runClass,
            input,
            directory.path.toString(),
            runexec.executable,
            runexec.version,
        )
        val command = listOf(java) + ManagementFactory.getRuntimeMXBean().inputArguments + arguments
        val loadBefore = LoadAverage.now()
        val jvm = try {
            runexec.run(command, Path("").toAbsolutePath(), directory.path.resolve("jvm.out"), directory.path.resolve("jvm.err"), timeLimit)
        } catch (exception: MeasurementFailedException) {
            return Measured(HostState(loadBefore, LoadAverage.now()), timeLimit, null, emptyList(), Failure(Stage.Measurement, exception.stackTraceToString()))
        }
        return directory.read(resultSerializer, HostState(loadBefore, LoadAverage.now()), timeLimit, jvm)
    }
}
