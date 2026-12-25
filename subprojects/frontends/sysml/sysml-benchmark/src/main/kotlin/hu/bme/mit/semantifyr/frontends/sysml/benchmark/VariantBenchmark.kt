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
import kotlin.io.path.Path
import kotlin.io.path.isDirectory

class VariantBenchmark(
    private val settings: Settings = Settings.given(),
    private val launcher: String = given("launcher"),
    private val languageLauncher: String = given("languageLauncher"),
    private val libraries: Path = Path(given("libraries")),
) : Benchmark<VerificationResult?>() {
    override fun setUp() {
        for (library in settings.libraries) {
            check(libraries.resolve(library).isDirectory()) {
                "the library $library is missing in $libraries"
            }
        }
        settings.checkModelsPresent()
        settings.checkBackendsAvailable()
    }

    override fun measure(environment: BenchmarkEnvironment, run: BenchmarkRun<VerificationResult?>) {
        run.record(LibraryChanges(libraryChanges(libraries, settings.libraries)))
        val launcherRuns = LauncherRuns(settings, launcher, environment, run)
        launcherRuns.prepare()
        for (model in settings.models()) {
            val translated = launcherRuns.translate(model)
            for (cell in launcherRuns.cellsOf(model)) {
                for (library in settings.libraries) {
                    val command = listOf(languageLauncher, "verify", "--library", libraries.resolve(library).toString())
                    launcherRuns.decides(VariantCell(library, cell), command, translated)
                }
            }
        }
    }
}
