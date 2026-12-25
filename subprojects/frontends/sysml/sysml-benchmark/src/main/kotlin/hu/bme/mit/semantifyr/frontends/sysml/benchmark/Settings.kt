/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backends.theta.executor.THETA_DEFAULT_IMAGE
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorChoice
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaXstsExecutor
import hu.bme.mit.semantifyr.benchmark.ContextSource
import hu.bme.mit.semantifyr.benchmark.benchmarkJson
import hu.bme.mit.semantifyr.benchmark.commandOutputOrNull
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.portfolios.Backends
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.nullable
import kotlinx.serialization.builtins.serializer
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isRegularFile
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.readText
import kotlin.time.Duration

const val PORTFOLIO = "portfolio"

@Serializable
data class Settings(
    val manifests: List<String> = emptyList(),
    val largestSizes: Map<ModelFamily, Int> = emptyMap(),
    val libraries: List<String> = emptyList(),
    val backends: List<String>,
    val optimizations: List<OptimizationPreset>,
    val repetitions: Int,
    val caseTimeLimit: Duration,
    val processTimeLimit: Duration,
    val memoryLimitBytes: Long,
    val thetaExecutor: ThetaExecutorChoice,
) {
    init {
        val known = Backends.all.map {
            it.id
        } + PORTFOLIO
        require(known.containsAll(backends)) {
            "the backends are among $known, not $backends"
        }
        require(processTimeLimit > caseTimeLimit) {
            "a process gets more time than its case, or no cut case leaves a report"
        }
    }

    fun models(): List<MeasuredModel> {
        return manifests.flatMap { directory ->
            CaseManifest.load(Path(directory)).models.map {
                val file = Path(directory).resolve(it.file)
                MeasuredModel(file.nameWithoutExtension, null, file, it.cases)
            }
        }
    }

    fun checkModelsPresent() {
        for (model in models()) {
            check(model.file.isRegularFile()) {
                "the model ${model.file} is missing"
            }
        }
    }

    fun checkBackendsAvailable() {
        val environment = ExecutionEnvironment.builder()
            .put(ThetaExecutorKey) {
                ThetaXstsExecutor.of(thetaExecutor, THETA_DEFAULT_IMAGE)
            }
            .build()
        val used = Backends.all.filter {
            it.id in backends || PORTFOLIO in backends
        }
        for (registered in used) {
            val availability = environment.availability(registered.backend.executorKey)
            check(availability is AvailabilityReport.Available) {
                "${registered.id} is not available: $availability"
            }
        }
    }

    companion object {
        fun load(file: Path): Settings {
            val settings = benchmarkJson.decodeFromString<Settings>(file.readText())
            return settings.copy(
                manifests = settings.manifests.map {
                    file.toAbsolutePath().resolveSibling(it).normalize().toString()
                },
            )
        }

        fun given(): Settings {
            return load(Path(given("settings")))
        }
    }
}

class SettingsSource(
    private val settings: Settings,
) : ContextSource<Settings>("settings", Settings.serializer()) {
    override fun record(): Settings {
        return settings
    }
}

object BackendVersions : ContextSource<Map<String, String?>>("backends", MapSerializer(String.serializer(), String.serializer().nullable)) {
    override fun record(): Map<String, String?> {
        return mapOf(
            "theta" to firstLineOrNull("theta-xsts-cli --version"),
            // nuXmv prints its version only in its help, on the error output and with exit code 2
            "nuxmv" to firstLineOrNull("nuXmv -h 2>&1"),
            "spin" to firstLineOrNull("spin -V"),
            "uppaal" to firstLineOrNull("verifyta -v"),
        )
    }

    private fun firstLineOrNull(command: String): String? {
        return commandOutputOrNull("sh", "-c", "$command | head -n 1")
    }
}

fun given(name: String): String {
    return checkNotNull(System.getProperty("benchmark.$name")) {
        "benchmark.$name is not given"
    }
}
