/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import hu.bme.mit.semantifyr.backend.execution.ExecutionEnvironment
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.FakeBackend
import hu.bme.mit.semantifyr.verifier.FakeConfig
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.fakeMetadata
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import org.junit.jupiter.api.Assumptions.assumeTrue
import java.nio.file.Path
import java.time.Duration

fun fakePortfolio(id: String, vararg verdicts: VerificationVerdict): SingleBackendPortfolio<FakeConfig> {
    val remaining = ArrayDeque(verdicts.toList())
    val backend = FakeBackend(id) {
        BackendVerificationResult(verdict = remaining.removeFirst(), metadata = fakeMetadata(id))
    }
    return SingleBackendPortfolio(backend, FakeConfig(id))
}

class FakePortfolioVerifierFactory(
    injector: Injector,
    private val fakePortfolio: VerificationPortfolio,
) : SemantifyrVerifierFactory(injector) {
    override fun create(
        portfolio: VerificationPortfolio,
        environment: ExecutionEnvironment,
        timeout: Duration,
        artifactConfig: ArtifactConfig,
        outputDirectory: Path,
        optimizationConfig: OptimizationConfig,
    ): SemantifyrVerifier {
        return super.create(fakePortfolio, environment, timeout, artifactConfig, outputDirectory, optimizationConfig)
    }
}

fun assumeDefaultPortfolioAvailable() {
    assumeTrue(Portfolios.Default.availability() == AvailabilityReport.Available, "the default portfolio is unavailable here")
}

inline fun <reified T> jsonLines(output: String): List<T> {
    return output.lines().filter {
        it.isNotBlank()
    }.map {
        jsonLineFormat.decodeFromString<T>(it)
    }
}
