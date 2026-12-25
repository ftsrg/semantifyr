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

class ModelBenchmark(
    private val settings: Settings = Settings.given(),
    private val launcher: String = given("launcher"),
) : Benchmark<VerificationResult?>() {
    override fun setUp() {
        settings.checkModelsPresent()
        settings.checkBackendsAvailable()
    }

    override fun measure(environment: BenchmarkEnvironment, run: BenchmarkRun<VerificationResult?>) {
        val launcherRuns = LauncherRuns(settings, launcher, environment, run)
        launcherRuns.prepare()
        for (model in settings.models()) {
            launcherRuns.measureFrontend(model)
            for (cell in launcherRuns.cellsOf(model)) {
                launcherRuns.decides(cell, model)
            }
        }
    }
}
