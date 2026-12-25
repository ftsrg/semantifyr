/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.testing

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.coverage.recording.CoverageConfiguration
import hu.bme.mit.semantifyr.coverage.recording.CoverageRecordingVerifierFactory
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.frontends.sysml.SysMLv2Frontend
import hu.bme.mit.semantifyr.frontends.sysml.SysMLv2Variant
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.assertVerdict
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import org.assertj.core.api.Assertions.assertThat
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class SysMLv2FrontendTestHelper {

    private val logger by loggerFactory()

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val loader = injector.getInstance(SemantifyrLoader::class.java)
    private val verifierTestHelper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)

    fun buildFrontend(
        sourcePath: Path,
        portfolio: VerificationPortfolio,
        outputDirectory: Path,
        variant: SysMLv2Variant = SysMLv2Variant.Default,
        timeout: Duration = 2.minutes,
        artifacts: ArtifactConfig = ArtifactConfig.ALL,
        environment: ExecutionEnvironment = ExecutionEnvironment.Empty,
        coverage: CoverageConfiguration? = null,
    ): SysMLv2Frontend {
        val verifierFactory = if (coverage == null) {
            SemantifyrVerifierFactory(injector)
        } else {
            CoverageRecordingVerifierFactory(injector, coverage, SemantifyrVerifierFactory(injector))
        }
        return SysMLv2Frontend.Builder()
            .source(sourcePath)
            .variant(variant)
            .injector(injector)
            .loader(loader)
            .verifierFactory(verifierFactory)
            .portfolio(portfolio)
            .environment(environment)
            .timeout(timeout)
            .artifacts(artifacts)
            .outputDirectory(outputDirectory)
            .build()
    }

    fun buildFrontend(
        entry: CorpusEntry,
        portfolio: VerificationPortfolio,
        outputDirectory: Path,
    ): SysMLv2Frontend {
        return buildFrontend(entry.modelPath, portfolio, outputDirectory)
    }

    private fun verificationCase(frontend: SysMLv2Frontend, entry: CorpusEntry): VerificationCase {
        return frontend.verificationCases().single {
            it.qualifiedName.substringAfterLast("::") == entry.case.name
        }
    }

    suspend fun checkVerificationCase(
        frontend: SysMLv2Frontend,
        entry: CorpusEntry,
    ) {
        val case = verificationCase(frontend, entry)
        val result = frontend.verify(case).outcome.report.result
        assertVerdict(case.qualifiedName, entry.case.expectedVerdict, result)
    }

    // the trace command writes a trace only after SysIDE validates it against the model, so the check is that it is this run's
    suspend fun checkSysMLTrace(
        frontend: SysMLv2Frontend,
        entry: CorpusEntry,
    ): Path? {
        val case = verificationCase(frontend, entry)
        val result = frontend.verify(case)
        val verdict = result.outcome.report.result.verdict
        assertVerdict(case.qualifiedName, entry.case.expectedVerdict, result.outcome.report.result)
        if (result.outcome.report.trace == null) {
            assertThat(result.tracePath).describedAs("SysML trace of $entry, which has no witness").isNull()
            return null
        }
        val tracePath = result.tracePath
        assertThat(tracePath).describedAs("SysML trace of $entry").isNotNull().isRegularFile()
        val traceVerdict = when (verdict) {
            VerificationVerdict.Passed -> "pass"
            VerificationVerdict.Failed -> "fail"
            else -> error("A $verdict run has no trace")
        }
        assertThat(checkNotNull(tracePath).readText()).describedAs("SysML trace of $entry").contains(
            "package ${entry.case.name}Trace {",
            "return :>> verdict = VerdictKind::$traceVerdict;",
        )
        return tracePath
    }

    fun expectsWitness(
        frontend: SysMLv2Frontend,
        entry: CorpusEntry,
    ): Boolean {
        return verifierTestHelper.expectsWitness(verificationCase(frontend, entry), entry.case.expectedVerdict)
    }

    suspend fun checkConformance(
        frontend: SysMLv2Frontend,
        entry: CorpusEntry,
        validationPortfolio: VerificationPortfolio? = null,
    ) {
        verifierTestHelper.checkTestModel(
            context = frontend.modelContext,
            case = verificationCase(frontend, entry),
            verificationPortfolio = frontend.portfolio,
            outputDirectory = frontend.outputDirectory,
            validationPortfolio = validationPortfolio,
            timeout = frontend.timeout,
            expectedVerdict = entry.case.expectedVerdict,
        )
    }

    companion object {
        val EXAMPLES_ROOT: Path = Path("..", "models", "examples")

        val TESTS_ROOT: Path = Path("..", "models", "tests")

        val NIGHTLY_ROOT: Path = Path("..", "models", "nightly")

        val UNIT_ROOT: Path = Path("..", "models", "unit")

        @JvmStatic
        fun manifestDirectories(): List<Path> {
            return Path("..", "models").walk().filter {
                it.name == "manifest.json" && it.parent != UNIT_ROOT
            }.map {
                it.parent
            }.sorted().toList()
        }

        val corpusEntries: List<CorpusEntry>
            get() {
                return manifestDirectories().filter {
                    it != NIGHTLY_ROOT
                }.flatMap {
                    SysMLCorpus.entries(it)
                }
            }

        // the SysML CLI reads every model next to the source, so the fixture gets a workspace of its own
        fun guardedInitialTransitionModel(fixture: Path, workspace: Path): Path {
            val model = CaseManifest.load(fixture).models.single().file
            workspace.createDirectories()
            return fixture.resolve(model).copyTo(workspace.resolve(model), overwrite = true)
        }

        fun testArtifactRoot(testClass: Class<*>): Path {
            return Path("build", "test-artifacts", testClass.simpleName)
        }
    }
}
