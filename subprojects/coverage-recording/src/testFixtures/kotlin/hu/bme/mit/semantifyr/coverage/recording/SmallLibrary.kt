/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.readCoverageFile
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

class RecordedVerification(
    val outcome: VerificationOutcome,
    val coverage: CoverageFile,
)

class SmallLibrary(
    private val directory: Path,
    private val name: String = "lamps",
    val injector: Injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration(),
) {
    val folder = directory.resolve("library")

    private val cases by lazy {
        val library = copy("library.semantifyr", folder.resolve("nested"))
        val model = copy("cases.semantifyr", directory)
        val context = injector.getInstance(SemantifyrLoader::class.java)
            .startContext()
            .loadLibraries(library.parent.parent)
            .loadModel(model)
            .buildAndResolve()
        injector.getInstance(VerificationCaseDiscoverer::class.java).discover(context)
    }

    private fun copy(file: String, target: Path): Path {
        val content = checkNotNull(javaClass.getResource("/$name/$file")).readText()
        return target.createDirectories().resolve(file).also {
            it.writeText(content)
        }
    }

    fun case(name: String): VerificationCase {
        return cases.single {
            it.classDeclaration.name == name
        }
    }

    fun verifier(
        portfolio: VerificationPortfolio,
        coverage: CoverageConfiguration?,
        timeout: Duration = 5.minutes,
    ): SemantifyrVerifier {
        val ordinary = SemantifyrVerifierFactory(injector)
        val factory = if (coverage == null) {
            ordinary
        } else {
            CoverageRecordingVerifierFactory(injector, coverage, ordinary)
        }
        return factory.create(
            portfolio,
            ExecutionEnvironment.Empty,
            timeout.toJavaDuration(),
            ArtifactConfig.NONE,
            directory.resolve("output"),
            OptimizationConfig.ALL,
        )
    }

    suspend fun record(
        caseName: String,
        portfolio: VerificationPortfolio,
        coverage: CoverageConfiguration = CoverageConfiguration(CoverageTime.VerificationTime, recordsSteps = true),
        timeout: Duration = 5.minutes,
    ): RecordedVerification {
        return recorded(verifier(portfolio, coverage, timeout).verify(case(caseName)))
    }

    fun recorded(outcome: VerificationOutcome): RecordedVerification {
        return RecordedVerification(outcome, readCoverageFile(outcome.reportPath.resolveSibling(COVERAGE_FILE_NAME)))
    }
}
