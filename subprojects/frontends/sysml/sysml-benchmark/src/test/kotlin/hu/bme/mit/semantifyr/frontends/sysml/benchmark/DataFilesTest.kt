/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backend.BackendMetrics
import hu.bme.mit.semantifyr.backend.VerificationMetadata
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.benchmark.BenchmarkEnvironment
import hu.bme.mit.semantifyr.benchmark.BenchmarkRun
import hu.bme.mit.semantifyr.benchmark.Call
import hu.bme.mit.semantifyr.benchmark.Failure
import hu.bme.mit.semantifyr.benchmark.HostState
import hu.bme.mit.semantifyr.benchmark.LoadAverage
import hu.bme.mit.semantifyr.benchmark.Measured
import hu.bme.mit.semantifyr.benchmark.ProcessObservation
import hu.bme.mit.semantifyr.benchmark.Runexec
import hu.bme.mit.semantifyr.benchmark.SpanObservation
import hu.bme.mit.semantifyr.benchmark.Stage
import hu.bme.mit.semantifyr.benchmark.benchmarkJson
import hu.bme.mit.semantifyr.compiler.pipeline.context.CompilationMetrics
import hu.bme.mit.semantifyr.compiler.pipeline.context.ModelSize
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset
import hu.bme.mit.semantifyr.verifier.VerificationMetrics
import hu.bme.mit.semantifyr.verifier.VerificationResult
import hu.bme.mit.semantifyr.verifier.VerifierMetrics
import hu.bme.mit.semantifyr.verifier.discovery.ManifestVerdict
import kotlinx.serialization.builtins.nullable
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readLines
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class DataFilesTest {

    @TempDir
    lateinit var directory: Path

    private val run = BenchmarkRun<VerificationResult?>("ModelBenchmark", "2026-12-24T08:00:00Z", mutableMapOf())

    private fun add(
        cell: Cell,
        calls: List<Call<VerificationResult?>>,
        failure: Failure? = null,
    ) {
        val load = LoadAverage(0.1, 0.1, 0.1)
        val environment = BenchmarkEnvironment(Runexec("runexec", "runexec 3.35"), directory, null)
        run.add(environment, cell.toString(), cell, Measured(HostState(load, load), 90.seconds, null, calls, failure))
    }

    private fun addFrontend(
        model: String,
        size: Int?,
        seconds: Int,
    ) {
        val span = SpanObservation(FRONTEND_SPAN, seconds.seconds.inWholeNanoseconds)
        add(FrontendCell(model, size), listOf(Call(false, listOf(span), emptyList(), null)))
    }

    private fun addRun(
        cell: Cell,
        seconds: Double,
        result: VerificationResult?,
        terminationReason: String? = null,
    ) {
        val process = ProcessObservation("2026-12-24T08:00:00Z", seconds, seconds, 1024, terminationReason, null, null, null, null, null)
        add(cell, listOf(Call(false, emptyList(), listOf(process), result)))
    }

    private fun cell(
        case: String,
        optimization: OptimizationPreset,
        backend: String = "nuxmv",
    ): VerificationCell {
        return VerificationCell("doors", null, case, ManifestVerdict.Passed, optimization, backend)
    }

    private fun result(
        verdict: VerificationVerdict,
        compilerSeconds: Int = 1,
        backendSeconds: Int = 2,
        size: ModelSize = ModelSize(10, 20, 40),
    ): VerificationResult {
        return VerificationResult(
            metadata = VerificationMetadata(backendId = "nuxmv", startedAt = Instant.fromEpochSeconds(0)),
            verdict = verdict,
            metrics = VerificationMetrics(
                backend = BackendMetrics(),
                verifier = VerifierMetrics(
                    compilationDuration = compilerSeconds.seconds,
                    compilation = CompilationMetrics(createDuration = 1.nanoseconds, flattenedSize = size),
                    portfolioDuration = backendSeconds.seconds,
                ),
            ),
        )
    }

    private fun dataLines(name: String): List<String> {
        val file = directory.resolve("run.json")
        file.writeText(benchmarkJson.encodeToString(BenchmarkRun.serializer(VerificationResult.serializer().nullable), run))
        main(arrayOf(directory.resolve("data").toString(), file.toString()))
        return directory.resolve("data").resolve(name).readLines()
    }

    // Opens is decided both ways, Locks only with the optimizer, Counts is refused, and Alarms fails and is cut
    private fun addDoors() {
        addFrontend("doors", null, seconds = 1)
        addRun(cell("Opens", OptimizationPreset.All), 3.0, result(VerificationVerdict.Passed))
        addRun(cell("Opens", OptimizationPreset.All), 5.0, result(VerificationVerdict.Passed))
        addRun(cell("Opens", OptimizationPreset.None), 8.0, result(VerificationVerdict.Passed, 2, 4, ModelSize(20, 80, 40)))
        addRun(cell("Locks", OptimizationPreset.All), 4.0, result(VerificationVerdict.Passed))
        addRun(cell("Locks", OptimizationPreset.None), 90.0, null, terminationReason = "walltime")
        addRun(cell("Counts", OptimizationPreset.All), 2.0, result(VerificationVerdict.NotSupported))
        addRun(cell("Counts", OptimizationPreset.None), 2.0, result(VerificationVerdict.NotSupported))
        add(cell("Alarms", OptimizationPreset.All), emptyList(), Failure(Stage.Call, "the launcher left no report"))
        addRun(cell("Alarms", OptimizationPreset.None), 61.0, result(VerificationVerdict.Timeout))
        addRun(cell("Opens", OptimizationPreset.All, "spin"), 2.0, result(VerificationVerdict.Inconclusive))
    }

    @Test
    fun `a model's cases are counted by how they ended, and the median time is that of the decided ones`() {
        addDoors()

        assertThat(dataLines("models.csv")).containsExactly(
            "model,optimization,backend,cases,decided,refused,undecided,cut,failed,medianSeconds",
            "doors,All,nuxmv,4,2,1,0,0,1,4.0",
            "doors,None,nuxmv,4,1,1,0,2,0,8.0",
            "doors,All,spin,1,0,0,1,0,0,",
        )
    }

    @Test
    fun `a case is not decided when one of its repetitions is cut`() {
        addRun(cell("Opens", OptimizationPreset.All), 3.0, result(VerificationVerdict.Passed))
        addRun(cell("Opens", OptimizationPreset.All), 90.0, null, terminationReason = "walltime")

        assertThat(dataLines("models.csv")).last().isEqualTo("doors,All,nuxmv,1,0,0,0,1,0,")
    }

    @Test
    fun `the shares are those of the decided cases`() {
        addDoors()

        assertThat(dataLines("shares.csv")).containsExactly(
            "model,optimization,backend,decided,meanSeconds,frontendShare,compilerShare,backendShare",
            "doors,All,nuxmv,2,4.0,0.25,0.25,0.5",
            "doors,None,nuxmv,1,8.0,0.125,0.25,0.5",
        )
    }

    @Test
    fun `the optimizer's size factors are over the cases compiled both ways and its times over those decided both ways`() {
        addDoors()

        assertThat(dataLines("optimizer.csv")).containsExactly(
            "model,backend,cases,decidedBothWays,decidedOnlyWith,decidedOnlyWithout,variablesFactor,operationsFactor,expressionsFactor,compilerFactor,backendFactor,runFactor",
            "doors,nuxmv,4,1,1,0,1.5,2.5,1.0,2.0,2.0,2.0",
        )
        assertThat(dataLines("optimizer-cases.csv")).containsExactly(
            "model,case,backend,with,without",
            "doors,Locks,nuxmv,Decided,Cut",
        )
        assertThat(dataLines("disagreements.csv")).hasSize(1)
    }

    @Test
    fun `a case with two verdicts is listed with each`() {
        addRun(cell("Opens", OptimizationPreset.All), 3.0, result(VerificationVerdict.Passed))
        addRun(cell("Opens", OptimizationPreset.None), 3.0, result(VerificationVerdict.Failed))

        assertThat(dataLines("disagreements.csv")).containsExactly(
            "model,size,case,expectedVerdict,optimization,backend,verdict",
            "doors,,Opens,Passed,All,nuxmv,Passed",
            "doors,,Opens,Passed,None,nuxmv,Failed",
        )
    }

    @Test
    fun `a family's row holds its size, its compiled size, and its times`() {
        val cell = VerificationCell("parts", 4, "Passing", ManifestVerdict.Passed, OptimizationPreset.All, "nuxmv")
        addFrontend("parts", 4, seconds = 1)
        addRun(cell, 5.0, result(VerificationVerdict.Passed))
        addRun(cell.copy(size = 8), 61.0, result(VerificationVerdict.Timeout))

        assertThat(dataLines("families.csv")).containsExactly(
            "family,size,case,optimization,backend,outcome,variables,operations,expressions,frontendSeconds,compilerSeconds,backendSeconds,runSeconds",
            "parts,4,Passing,All,nuxmv,Decided,10,20,40,1.0,1.0,2.0,5.0",
            "parts,8,Passing,All,nuxmv,Cut,10,20,40,,,,",
        )
    }

    @Test
    fun `a case has a row for each library, which no other table counts`() {
        val cell = cell("Opens", OptimizationPreset.All)
        run.record(LibraryChanges(listOf(LibraryChange("window", 1, 12, 3))))
        addRun(VariantCell("default", cell), 3.0, result(VerificationVerdict.Failed))
        addRun(VariantCell("window", cell), 5.0, result(VerificationVerdict.Passed))
        addRun(VariantCell("interleaved", cell), 61.0, result(VerificationVerdict.Timeout))

        assertThat(dataLines("variants.csv")).containsExactly(
            "model,case,optimization,backend,library,outcome,verdict,seconds",
            "doors,Opens,All,nuxmv,default,Decided,Failed,3.0",
            "doors,Opens,All,nuxmv,window,Decided,Passed,5.0",
            "doors,Opens,All,nuxmv,interleaved,Cut,,",
        )
        assertThat(dataLines("library-changes.csv")).containsExactly(
            "library,files,addedLines,removedLines",
            "window,1,12,3",
        )
        assertThat(dataLines("models.csv")).hasSize(1)
        assertThat(dataLines("disagreements.csv")).hasSize(1)
    }
}
