/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorChoice
import hu.bme.mit.semantifyr.benchmark.BenchmarkEnvironment
import hu.bme.mit.semantifyr.benchmark.BenchmarkRun
import hu.bme.mit.semantifyr.benchmark.Runexec
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset
import hu.bme.mit.semantifyr.verifier.VerificationResult
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledOnOs
import org.junit.jupiter.api.condition.OS
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.setPosixFilePermissions
import kotlin.io.path.walk
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.seconds

class BenchmarksTest {

    @TempDir
    lateinit var directory: Path

    private val settings = Settings(
        backends = listOf("nuxmv", "spin"),
        optimizations = listOf(OptimizationPreset.All),
        repetitions = 1,
        caseTimeLimit = 60.seconds,
        processTimeLimit = 90.seconds,
        memoryLimitBytes = 4_000_000_000,
        thetaExecutor = ThetaExecutorChoice.Shell,
    )

    private fun standIn(resource: String): String {
        val script = directory.resolve(Path.of(resource).name)
        script.writeText(checkNotNull(javaClass.getResource(resource)).readText())
        script.setPosixFilePermissions(PosixFilePermissions.fromString("rwx------"))
        return script.toString()
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a family doubles until no series is left, and a series ends at the first size it does not decide`() {
        val benchmark = FamilyBenchmark(settings.copy(largestSizes = mapOf(ModelFamily.Parts to 64)), standIn("/stand-in-launcher.sh"))
        val environment = BenchmarkEnvironment(Runexec.probe(standIn("/runexec/stand-in.sh")), directory.resolve("benchmark"), null)
        val run = BenchmarkRun<VerificationResult?>("FamilyBenchmark", "2026-12-24T08:00:00Z", mutableMapOf())

        benchmark.measure(environment, run)

        assertThat(run.configurations.keys).containsExactly(
            "parts-2/Passing/all/nuxmv",
            "parts-2/Passing/all/spin",
            "parts-2/Failing/all/nuxmv",
            "parts-2/Failing/all/spin",
            "parts-2/frontend",
            "parts-4/Passing/all/nuxmv",
            "parts-4/Passing/all/spin",
            "parts-4/Failing/all/nuxmv",
            "parts-4/Failing/all/spin",
            "parts-4/frontend",
            "parts-8/Passing/all/nuxmv",
            "parts-8/Failing/all/nuxmv",
        )
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `every launcher run is under the memory limit`() {
        val benchmark = FamilyBenchmark(settings.copy(largestSizes = mapOf(ModelFamily.Parts to SMALLEST_SIZE)), standIn("/stand-in-launcher.sh"))
        val environment = BenchmarkEnvironment(Runexec.probe(standIn("/runexec/stand-in.sh")), directory.resolve("benchmark"), null)
        val run = BenchmarkRun<VerificationResult?>("FamilyBenchmark", "2026-12-25T08:00:00Z", mutableMapOf())

        benchmark.measure(environment, run)

        val processes = run.repetitions.flatMap {
            it.measuredCall?.processes.orEmpty()
        }
        assertThat(processes).hasSize(4).allMatch {
            it.peakMemoryBytes == settings.memoryLimitBytes
        }
    }

    @Test
    @EnabledOnOs(OS.LINUX)
    fun `a model is translated once and every library verifies its cases`() {
        directory.resolve("manifest.json").writeText("""{ "models": [ { "file": "doors.sysml", "cases": [ { "name": "Opens", "verdict": "Passed" } ] } ] }""")
        directory.resolve("doors.sysml").writeText("part def Doors;")
        val libraries = directory.resolve("libraries")
        for (library in listOf("default", "window")) {
            libraries.resolve(library).createDirectories().resolve("Ports.semantifyr").writeText(library)
        }
        val launcher = standIn("/stand-in-launcher.sh")
        val benchmark = VariantBenchmark(settings.copy(manifests = listOf(directory.toString()), libraries = listOf("default", "window")), launcher, launcher, libraries)
        val environment = BenchmarkEnvironment(Runexec.probe(standIn("/runexec/stand-in.sh")), directory.resolve("benchmark"), null)
        val run = BenchmarkRun<VerificationResult?>("VariantBenchmark", "2026-12-25T08:00:00Z", mutableMapOf())

        benchmark.measure(environment, run)

        assertThat(run.configurations.keys).containsExactly(
            "default/doors/Opens/all/nuxmv",
            "window/doors/Opens/all/nuxmv",
            "default/doors/Opens/all/spin",
            "window/doors/Opens/all/spin",
        )
        assertThat(run.repetitions).noneMatch {
            it.failure != null
        }
        assertThat(directory.resolve("benchmark").walk().filter { it.name == "doors.semantifyr" }.toList()).hasSize(1)
    }

    @Test
    fun `a missing library fails the benchmark before it measures`() {
        val benchmark = VariantBenchmark(settings.copy(libraries = listOf("window")), "launcher", "launcher", directory)

        assertThatThrownBy {
            benchmark.setUp()
        }.hasMessageContaining("the library window is missing")
    }

    @Test
    fun `a missing model fails the benchmark before it measures`() {
        directory.resolve("manifest.json").writeText("""{ "models": [ { "file": "absent.sysml", "cases": [] } ] }""")
        val benchmark = ModelBenchmark(settings.copy(manifests = listOf(directory.toString())), "launcher")

        assertThatThrownBy {
            benchmark.setUp()
        }.hasMessageContaining("absent.sysml is missing")
    }
}
