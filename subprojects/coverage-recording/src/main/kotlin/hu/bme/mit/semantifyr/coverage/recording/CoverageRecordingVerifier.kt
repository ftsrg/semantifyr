/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationObserver
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPass
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.writeCoverageFile
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.nio.file.Path
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration
import kotlin.time.toKotlinDuration

class CoverageConfiguration(
    val upTo: CoverageTime,
    val recordsSteps: Boolean = false,
)

class CoverageRecordingVerifierFactory(
    private val injector: Injector,
    private val coverage: CoverageConfiguration,
    private val verifierFactory: SemantifyrVerifierFactory,
) : SemantifyrVerifierFactory(injector) {

    override fun create(
        portfolio: VerificationPortfolio,
        environment: ExecutionEnvironment,
        timeout: java.time.Duration,
        artifactConfig: ArtifactConfig,
        outputDirectory: Path,
        optimizationConfig: OptimizationConfig,
    ): SemantifyrVerifier {
        val verifier = verifierFactory.create(portfolio, environment, timeout, artifactConfig, outputDirectory, optimizationConfig)
        // it keeps what the case's own property depends on, and the rounds ask for more
        val optimizationOfFlags = OptimizationConfig(optimizationConfig.enabled - OptimizationPass.DeadCodeRemoval)
        val roundRunner = RoundRunner(injector, portfolio, environment, timeout.toKotlinDuration(), optimizationOfFlags)
        return CoverageRecordingVerifier(verifier, injector.getInstance(LibraryCatalogueProvider::class.java), CoverageRecording(injector, coverage, roundRunner))
    }
}

class CoverageRecordingVerifier(
    private val verifier: SemantifyrVerifier,
    private val catalogueProvider: LibraryCatalogueProvider,
    private val recording: CoverageRecording,
) : SemantifyrVerifier by verifier {

    private val logger by loggerFactory()

    override suspend fun verify(verificationCase: VerificationCase, progressContext: ProgressContext): VerificationOutcome {
        val catalogue = unlessItFails(verificationCase) {
            catalogueProvider.getCatalogue(verificationCase.classDeclaration.eResource().resourceSet)
        } ?: return verifier.verify(verificationCase, progressContext)
        val recorder = recording.recorder(catalogue)
        val outcome = verifier.verify(verificationCase, progressContext, recorder ?: CompilationObserver.None)
        unlessItFails(verificationCase) {
            val coverage = recording.record(verificationCase, catalogue, recorder, outcome.reportPath.parent, progressContext)
            val path = outcome.reportPath.resolveSibling(COVERAGE_FILE_NAME)
            writeCoverageFile(path, CoverageFile(catalogue.library, coverage))
            logger.info { "[${verificationCase.qualifiedName}] wrote coverage to $path" }
        }
        return outcome
    }

    // the verdict stands, whatever happens to its coverage
    private inline fun <T> unlessItFails(verificationCase: VerificationCase, block: () -> T): T? {
        try {
            return block()
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: Exception) {
            logger.warn(exception) { "[${verificationCase.qualifiedName}] coverage could not be recorded" }
        }
        return null
    }
}
