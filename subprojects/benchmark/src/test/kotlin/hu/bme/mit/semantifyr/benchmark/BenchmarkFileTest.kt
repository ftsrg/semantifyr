/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class BenchmarkFileTest {

    private fun recordedRunexecOutput(name: String): String {
        return checkNotNull(javaClass.getResource("/runexec/$name.txt")).readText()
    }

    @Test
    fun `a finished process is read from runexec's output`() {
        val observation = ProcessObservation.parse(recordedRunexecOutput("finished"))

        assertThat(observation).isEqualTo(
            ProcessObservation(
                startTime = "2026-11-17T08:39:59.123918+01:00",
                wallTimeSeconds = 0.20866857992950827,
                cpuTimeSeconds = 0.003776,
                peakMemoryBytes = 520192,
                terminationReason = null,
                exitCode = 0,
                exitSignal = null,
                cpuPressureSeconds = 0.001636,
                ioPressureSeconds = 0.0,
                memoryPressureSeconds = 0.0,
            ),
        )
    }

    @Test
    fun `a process cut at its time limit is read with its signal and reason`() {
        val observation = ProcessObservation.parse(recordedRunexecOutput("cut-at-time-limit"))

        assertThat(observation.terminationReason).isEqualTo("walltime")
        assertThat(observation.exitSignal).isEqualTo(9)
        assertThat(observation.exitCode).isNull()
        assertThat(observation.wallTimeSeconds).isEqualTo(2.007904615951702)
    }

    @Test
    fun `a process cut at its memory limit is read with another reason than one cut at its time limit`() {
        val observation = ProcessObservation.parse(recordedRunexecOutput("cut-at-memory-limit"))

        assertThat(observation.terminationReason).isEqualTo("memory")
        assertThat(observation.exitSignal).isEqualTo(9)
        assertThat(observation.exitCode).isNull()
    }

    @Test
    fun `a process runexec could not start is a failed measurement`() {
        assertThatThrownBy {
            ProcessObservation.parse(recordedRunexecOutput("failed-to-start"))
        }.isInstanceOf(MeasurementFailedException::class.java)
    }

    @Test
    fun `a recorded context reads back by its source`() {
        val run = BenchmarkRun<BackendAnswer>("CellBenchmark", "2026-11-17T08:39:59Z", mutableMapOf())
        run.record(CodeRevision)
        val serializer = BenchmarkRun.serializer(BackendAnswer.serializer())
        val written = benchmarkJson.encodeToString(serializer, run)

        val read = benchmarkJson.decodeFromString(serializer, written)

        assertThat(read.context(CodeRevision)).isNotNull.isEqualTo(run.context(CodeRevision))
    }
}
