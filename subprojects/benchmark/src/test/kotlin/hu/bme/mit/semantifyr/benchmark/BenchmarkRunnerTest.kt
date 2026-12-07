/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.readText
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.writeText

class StoppingBenchmark : Benchmark<BackendAnswer>() {
    override fun measure(environment: BenchmarkEnvironment): BenchmarkRun<BackendAnswer> {
        val run = BenchmarkRun<BackendAnswer>()
        val measured = environment.inThisJvm {
            BackendAnswer("Passed", null)
        }
        run.add(environment, "crossroads/all", ModelCell("crossroads", emptySet()), measured)
        error("the prework of the next repetition failed")
    }
}

class BenchmarkRunnerTest {

    @TempDir
    lateinit var directory: Path

    private fun standIn(name: String): String {
        val script = directory.resolve(name)
        script.writeText(checkNotNull(javaClass.getResource("/runexec/$name")).readText())
        script.setPosixFilePermissions(PosixFilePermissions.fromString("rwx------"))
        return script.toString()
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a measurement runexec fails is the repetition's failure and not the result the benchmark made of it`() {
        val environment = BenchmarkEnvironment(Runexec.probe(standIn("measuring-nothing.sh")), directory.resolve("benchmark"), null)

        val measured = environment.inThisJvm { measurement ->
            val processes = measurement.measured().processes
            try {
                processes.run(listOf("echo"), processes.directory, processes.directory.resolve("out"), processes.directory.resolve("err"))
                BackendAnswer("Passed", null)
            } catch (exception: Exception) {
                BackendAnswer("Errored", exception.message)
            }
        }

        assertThat(measured.failure?.stage).isEqualTo(Stage.Measurement)
        assertThat(measured.calls).isEmpty()
        assertThat(measured.jvm).isNull()
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a measure that stops leaves the repetitions added before it in the run's file`() {
        val outputDirectory = directory.resolve("benchmark")

        assertThatThrownBy {
            measureAndWrite(StoppingBenchmark(), standIn("stand-in.sh"), outputDirectory)
        }.hasMessageContaining("prework")

        val file = outputDirectory.resolve("StoppingBenchmark").listDirectoryEntries("*.json").single()
        val run = benchmarkJson.decodeFromString(BenchmarkRun.serializer(BackendAnswer.serializer()), file.readText())
        assertThat(run.repetitions).hasSize(1)
        assertThat(run.context(CodeRevision)).isNotNull()
    }
}
