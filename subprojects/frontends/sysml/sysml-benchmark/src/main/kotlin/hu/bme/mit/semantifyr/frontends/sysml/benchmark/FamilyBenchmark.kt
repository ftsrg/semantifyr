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
import java.nio.file.Path
import kotlin.io.path.writeText

class FamilyBenchmark(
    private val settings: Settings = Settings.given(),
    private val launcher: String = givenLauncher(),
) : Benchmark<VerificationResult?>() {
    override fun setUp() {
        settings.checkBackendsAvailable()
    }

    override fun measure(environment: BenchmarkEnvironment, run: BenchmarkRun<VerificationResult?>) {
        run.record(SettingsSource(settings))
        run.record(BackendVersions)
        val launcherRuns = LauncherRuns(settings, launcher, environment, run)
        launcherRuns.unpackLibraries()
        for ((family, largestSize) in settings.largestSizes) {
            grow(family, largestSize, launcherRuns, environment.nextDirectory())
        }
    }

    // a series is one case on one backend, and it ends at the first size that is not decided
    private fun grow(
        family: ModelFamily,
        largestSize: Int,
        launcherRuns: LauncherRuns,
        directory: Path,
    ) {
        var size = SMALLEST_SIZE
        var series = launcherRuns.cellsOf(modelOf(family, size, directory))
        while (series.isNotEmpty() && size in SMALLEST_SIZE..largestSize) {
            val model = modelOf(family, size, directory)
            series = series.map {
                it.copy(size = model.size)
            }.filter {
                launcherRuns.decides(it, model)
            }
            if (series.isNotEmpty()) {
                launcherRuns.measureFrontend(model)
            }
            size *= 2
        }
    }

    private fun modelOf(
        family: ModelFamily,
        size: Int,
        directory: Path,
    ): MeasuredModel {
        val name = family.name.lowercase()
        val file = directory.resolve("$name-$size.sysml")
        file.writeText(family.model(size))
        return MeasuredModel(name, size, file, ModelFamily.cases)
    }
}
