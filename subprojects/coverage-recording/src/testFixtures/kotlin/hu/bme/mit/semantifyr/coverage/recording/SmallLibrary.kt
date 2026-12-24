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
) {
    val injector: Injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()

    fun case(name: String): VerificationCase {
        val library = directory.resolve("library").createDirectories()
        copy("library.semantifyr", library.resolve("electric").createDirectories())
        copy("cases.semantifyr", directory)
        val context = injector.getInstance(SemantifyrLoader::class.java)
            .startContext()
            .loadLibraries(library)
            .loadModel(directory.resolve("cases.semantifyr"))
            .buildAndResolve()
        return injector.getInstance(VerificationCaseDiscoverer::class.java).discover(context).single {
            it.classDeclaration.name == name
        }
    }

    private fun copy(name: String, target: Path) {
        val content = checkNotNull(javaClass.getResource("/${this.name}/$name")).readText()
        target.resolve(name).writeText(content)
    }

    fun verifier(
        portfolio: VerificationPortfolio,
        coverage: CoverageConfiguration?,
        output: Path = directory.resolve("output"),
        timeout: Duration = 5.minutes,
    ): SemantifyrVerifier {
        val factory = if (coverage == null) {
            SemantifyrVerifierFactory(injector)
        } else {
            CoverageRecordingVerifierFactory(injector, coverage, SemantifyrVerifierFactory(injector))
        }
        return factory.create(
            portfolio,
            ExecutionEnvironment.Empty,
            timeout.toJavaDuration(),
            ArtifactConfig.NONE,
            output,
            OptimizationConfig.ALL,
        )
    }

    suspend fun record(
        caseName: String,
        portfolio: VerificationPortfolio,
        coverage: CoverageConfiguration,
        timeout: Duration = 5.minutes,
    ): RecordedVerification {
        val outcome = verifier(portfolio, coverage, timeout = timeout).verify(case(caseName))
        return RecordedVerification(outcome, readCoverageFile(outcome.reportPath.resolveSibling(COVERAGE_FILE_NAME)))
    }
}
