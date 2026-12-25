/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutorKey
import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.nameMapPath
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.portfolios.Backends
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.assumeBackendAvailable
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText

class LibraryVariantTest {
    companion object {
        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val loader = injector.getInstance(SemantifyrLoader::class.java)
        private val verifierTestHelper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)
        private val compiler = SysMLv2Compiler()
        private val nuxmv = SingleBackendPortfolio(Backends.Nuxmv.backend, NuxmvConfig.Ic3Invar)
        private val models = Path("models")
        private val libraries = Path("build", "libraries")
    }

    @TempDir
    lateinit var directory: Path

    @BeforeEach
    fun assumeNuxmvAvailable() {
        assumeBackendAvailable(NuxmvExecutorKey)
    }

    private suspend fun outcomesOf(translated: Path, library: String): Map<String, VerificationOutcome> {
        val context = loader.startContext()
            .loadLibraryPaths(listOf(libraries.resolve(library)))
            .loadModel(translated)
            .buildAndResolve()
        return verifierTestHelper.collectVerificationCases(context).associate {
            it.qualifiedName.substringAfterLast("::") to verifierTestHelper.runVerificationCase(context, it, nuxmv, directory.resolve(library))
        }
    }

    private fun verdictsOf(outcomes: Map<String, VerificationOutcome>): Map<String, VerificationVerdict> {
        return outcomes.mapValues {
            it.value.report.result.verdict
        }
    }

    @ParameterizedTest
    @CsvSource(
        "window, SignalAcceptedOnceReady",
        "interleaved, AnswerHeard",
    )
    suspend fun `a variant reaches what the default library does not, and its run has a trace`(variant: String, reached: String) {
        val model = models.resolve("$variant.sysml")
        val expected = CaseManifest.load(models).models.single {
            it.file == "$variant.sysml"
        }.cases.associate {
            it.name to it.expectedVerdict
        }
        val translated = compiler.compile(model, directory.resolve("$variant.semantifyr"))

        val outcomes = outcomesOf(translated, variant)

        assertThat(verdictsOf(outcomesOf(translated, "default"))).isEqualTo(expected)
        assertThat(expected).containsEntry(reached, VerificationVerdict.Failed)
        assertThat(verdictsOf(outcomes)).isEqualTo(expected + (reached to VerificationVerdict.Passed))
        val reportPath = outcomes.getValue(reached).reportPath
        val trace = compiler.trace(model, reportPath, nameMapPath(translated), reportPath.resolveSibling("trace.sysml"))
        assertThat(trace.readText()).contains("return :>> verdict = VerdictKind::pass;")
    }
}
