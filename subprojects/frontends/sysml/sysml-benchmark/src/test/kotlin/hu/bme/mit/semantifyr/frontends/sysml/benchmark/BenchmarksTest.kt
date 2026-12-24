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
import kotlin.io.path.name
import kotlin.io.path.setPosixFilePermissions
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
    fun `a missing model fails the benchmark before it measures`() {
        directory.resolve("manifest.json").writeText("""{ "models": [ { "file": "absent.sysml", "cases": [] } ] }""")
        val benchmark = ModelBenchmark(settings.copy(manifests = listOf(directory.toString())), "launcher")

        assertThatThrownBy {
            benchmark.setUp()
        }.hasMessageContaining("absent.sysml is missing")
    }
}
