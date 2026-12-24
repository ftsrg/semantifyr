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
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.writeCoverageFile
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import org.eclipse.emf.ecore.resource.ResourceSet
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
) : SemantifyrVerifierFactory(injector) {

    // building the catalogue reads the whole library, which the cases of one context share
    @Volatile
    private var latestCatalogue: LibraryCatalogue? = null

    private fun catalogueOf(resourceSet: ResourceSet): LibraryCatalogue {
        return latestCatalogue?.takeIf {
            it.resourceSet === resourceSet
        } ?: injector.getInstance(LibraryCatalogueBuilder::class.java).build(resourceSet).also {
            latestCatalogue = it
        }
    }

    override fun create(
        portfolio: VerificationPortfolio,
        environment: ExecutionEnvironment,
        timeout: java.time.Duration,
        artifactConfig: ArtifactConfig,
        outputDirectory: Path,
        optimizationConfig: OptimizationConfig,
    ): SemantifyrVerifier {
        val flagRuns = FlagRuns(injector, portfolio, environment, timeout.toKotlinDuration(), optimizationConfig)
        val recording = CoverageRecording(injector, coverage, flagRuns)
        return CoverageRecordingVerifier(recording, ::catalogueOf) { observer ->
            SemantifyrVerifier.Builder()
                .injector(injector)
                .portfolio(portfolio)
                .environment(environment)
                .timeout(timeout)
                .artifacts(artifactConfig)
                .outputDirectory(outputDirectory)
                .optimization(optimizationConfig)
                .compilationObserver(observer)
                .build()
        }
    }
}

class CoverageRecordingVerifier(
    private val recording: CoverageRecording,
    private val catalogueOf: (ResourceSet) -> LibraryCatalogue,
    private val verifierWith: (CompilationObserver) -> SemantifyrVerifier,
) : SemantifyrVerifier {

    private val logger by loggerFactory()

    override suspend fun verify(verificationCase: VerificationCase, progressContext: ProgressContext): VerificationOutcome {
        val catalogue = unlessItFails(verificationCase) {
            catalogueOf(verificationCase.classDeclaration.eResource().resourceSet)
        } ?: return verifierWith(CompilationObserver.None).verify(verificationCase, progressContext)
        val recorder = recording.recorder(catalogue)
        val outcome = verifierWith(recorder ?: CompilationObserver.None).verify(verificationCase, progressContext)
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

    override suspend fun verify(inlinedOxsts: InlinedOxsts, progressContext: ProgressContext): VerificationOutcome {
        return verifierWith(CompilationObserver.None).verify(inlinedOxsts, progressContext)
    }
}

