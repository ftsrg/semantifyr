/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.nameMapPath
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.resource.FileExtensionProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.time.toJavaDuration

class SysMLLibraryVariantTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val compiler = SysMLv2Compiler()

    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    suspend fun `a library that performs exhibited states only changes the verdict and the trace of the same translated model`() {
        val compiled = compiler.compile(MODEL, temporaryDirectory.resolve("part_states.semantifyr"))
        val default = extractDefaultLibrary("default")
        val exhibitedOnly = extractDefaultLibrary("exhibited-only")
        val parts = exhibitedOnly.resolve("Parts.semantifyr")
        assertThat(parts.readText()).contains(PLAIN_STATE_BRANCH)
        parts.writeText(parts.readText().replace(PLAIN_STATE_BRANCH, ""))

        assertThat(verdictOf(verify(compiled, default, "PlainStateReached"))).isEqualTo(VerificationVerdict.Passed)
        assertThat(verdictOf(verify(compiled, exhibitedOnly, "PlainStateReached"))).isEqualTo(VerificationVerdict.Failed)
        assertThat(traceOf(compiled, verify(compiled, default, "ExhibitedStateReached"))).contains(
            "event monitor.Supervising.start [1];",
            "event worker.Working.start [1];",
        )
        assertThat(traceOf(compiled, verify(compiled, exhibitedOnly, "ExhibitedStateReached")))
            .contains("event worker.Working.start [1];")
            .doesNotContain("Supervising")
    }

    private fun extractDefaultLibrary(name: String): Path {
        val directory = temporaryDirectory.resolve(name).createDirectories()
        return ClasspathBasedOxstsLibrary(
            injector.getInstance(FileExtensionProvider::class.java),
            injector.getInstance(ResourceUriProvider::class.java),
            javaClass.classLoader,
            SysMLv2Variant.Default.resourcePrefix,
            directory,
        ).extractedLibraryPath
    }

    private suspend fun verify(
        compiled: Path,
        library: Path,
        caseName: String,
    ): VerificationOutcome {
        val context = injector.getInstance(SemantifyrLoader::class.java).startContext()
            .loadLibraryPaths(listOf(library))
            .loadModel(compiled)
            .buildAndResolve()
        val case = injector.getInstance(VerificationCaseDiscoverer::class.java).discover(context).single {
            it.qualifiedName.endsWith("::$caseName")
        }
        val verifier = injector.getInstance(SemantifyrVerifierFactory::class.java).create(
            Portfolios.SmartFull,
            ExecutionEnvironment.Empty,
            SemantifyrVerifier.DEFAULT_TIMEOUT.toJavaDuration(),
            ArtifactConfig.NONE,
            temporaryDirectory.resolve("output").resolve(library.parent.fileName),
            SemantifyrVerifier.DEFAULT_OPTIMIZATION,
        )
        return verifier.verify(case)
    }

    private fun verdictOf(outcome: VerificationOutcome): VerificationVerdict {
        return outcome.report.result.verdict
    }

    private fun traceOf(compiled: Path, outcome: VerificationOutcome): String {
        return compiler.trace(MODEL, outcome.reportPath, nameMapPath(compiled), outcome.reportPath.resolveSibling("trace.sysml")).readText()
    }

    companion object {
        private val MODEL = Path("src", "integrationTest", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryVariantTest", "part_states.sysml")

        private val PLAIN_STATE_BRANCH = """
            | or {
            |    ownedStates(part, state)
            |    !exhibitState(part, _)
            |}
        """.trimMargin()
    }
}
