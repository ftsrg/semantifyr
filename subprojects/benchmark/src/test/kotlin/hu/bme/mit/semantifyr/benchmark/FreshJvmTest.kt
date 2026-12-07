/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.reflect.KClass
import kotlin.time.Duration.Companion.seconds

class FinishedRun(cell: ModelCell) : FreshJvmRun<BackendAnswer> {
    private val model = cell.model

    override fun run(measurement: Measurement): BackendAnswer {
        repeat(2) {
            measurement.warmUp().spans.measure(model) {
                model.length
            }
        }
        measurement.measured().spans.measure(model) {
            model.length
        }
        return BackendAnswer("Passed", null)
    }
}

class CutRun(cell: ModelCell) : FreshJvmRun<BackendAnswer> {
    private val model = cell.model

    override fun run(measurement: Measurement): BackendAnswer {
        repeat(2) {
            measurement.warmUp().spans.measure(model) {
                model.length
            }
        }
        measurement.measured()
        throw Error("cut at the time limit")
    }
}

class RefusingRun(cell: ModelCell) : FreshJvmRun<BackendAnswer> {
    private val model = cell.model

    override fun run(measurement: Measurement): BackendAnswer {
        measurement.warmUp().spans.measure(model) {
            model.length
        }
        measurement.measured()
        error("refused")
    }
}

class OutOfMemoryRun(cell: ModelCell) : FreshJvmRun<BackendAnswer> {
    init {
        throw OutOfMemoryError("setup of ${cell.model} ran out of memory")
    }

    override fun run(measurement: Measurement): BackendAnswer {
        return BackendAnswer("Passed", null)
    }
}

class FreshJvmTest {

    @TempDir
    lateinit var directory: Path

    private val jvm = ProcessObservation.parse(checkNotNull(javaClass.getResource("/runexec/finished.txt")).readText())

    private val hostState = HostState(LoadAverage(1.5, 2.0, 2.5), LoadAverage(1.6, 2.0, 2.5))

    private fun repeatAndRead(run: KClass<out FreshJvmRun<BackendAnswer>>): Measured<BackendAnswer> {
        val repetitionDirectory = RepetitionDirectory(directory)
        val input = benchmarkJson.encodeToString(ModelCell.serializer(), ModelCell("crossroads", emptySet()))
        FreshJvm.repeatInThisProcess(run.java.name, input, repetitionDirectory, Runexec("runexec", "runexec 3.35"))
        return repetitionDirectory.read(BackendAnswer.serializer(), hostState, 60.seconds, jvm)
    }

    @Test
    fun `a finished run is read as its warm-up calls and its measured call with the result`() {
        val measured = repeatAndRead(FinishedRun::class)

        assertThat(
            measured.calls.map {
                it.warmUp
            },
        ).containsExactly(true, true, false)
        assertThat(measured.calls.last().result).isEqualTo(BackendAnswer("Passed", null))
        assertThat(measured.failure).isNull()
        assertThat(measured.jvm).isEqualTo(jvm)
    }

    @Test
    fun `a run cut before its measured call is read as the calls it finished and no result`() {
        val measured = repeatAndRead(CutRun::class)

        assertThat(measured.calls).hasSize(2).allSatisfy {
            assertThat(it.warmUp).isTrue()
            assertThat(it.spans).hasSize(1)
            assertThat(it.result).isNull()
        }
    }

    @Test
    fun `a failed run is read as its failure beside the calls it finished before`() {
        val measured = repeatAndRead(RefusingRun::class)

        assertThat(measured.failure?.stage).isEqualTo(Stage.Call)
        assertThat(measured.failure?.stackTrace).contains("refused")
        assertThat(measured.calls).hasSize(1)
    }

    @Test
    fun `an error thrown while a fresh JVM creates its run is its failed setup`() {
        val measured = repeatAndRead(OutOfMemoryRun::class)

        assertThat(measured.failure?.stage).isEqualTo(Stage.Setup)
        assertThat(measured.failure?.stackTrace).contains("OutOfMemoryError")
        assertThat(measured.calls).isEmpty()
    }
}
