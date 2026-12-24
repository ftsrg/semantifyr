/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.benchmark.Benchmark
import hu.bme.mit.semantifyr.benchmark.BenchmarkEnvironment
import hu.bme.mit.semantifyr.benchmark.BenchmarkRun
import hu.bme.mit.semantifyr.verifier.VerificationResult
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import kotlin.io.path.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.nameWithoutExtension

class ModelBenchmark(
    private val settings: Settings = Settings.given(),
    private val launcher: String = givenLauncher(),
) : Benchmark<VerificationResult?>() {
    private val models = settings.manifests.flatMap { directory ->
        CaseManifest.load(Path(directory)).models.map {
            val file = Path(directory).resolve(it.file)
            MeasuredModel(file.nameWithoutExtension, null, file, it.cases)
        }
    }

    override fun setUp() {
        for (model in models) {
            check(model.file.isRegularFile()) {
                "the model ${model.file} is missing"
            }
        }
        settings.checkBackendsAvailable()
    }

    override fun measure(environment: BenchmarkEnvironment, run: BenchmarkRun<VerificationResult?>) {
        run.record(SettingsSource(settings))
        run.record(BackendVersions)
        val launcherRuns = LauncherRuns(settings, launcher, environment, run)
        launcherRuns.unpackLibraries()
        for (model in models) {
            launcherRuns.measureFrontend(model)
            for (cell in launcherRuns.cellsOf(model)) {
                launcherRuns.decides(cell, model)
            }
        }
    }
}
