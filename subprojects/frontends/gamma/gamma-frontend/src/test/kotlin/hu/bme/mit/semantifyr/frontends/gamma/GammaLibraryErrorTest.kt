/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma

import com.google.inject.Key
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.LocatedPatternViolation
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolation
import hu.bme.mit.semantifyr.frontends.gamma.discovery.GammaVerificationCaseDiscoverer
import hu.bme.mit.semantifyr.frontends.gamma.lang.GammaStandaloneSetup
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.testing.GammaFrontendTestHelper
import hu.bme.mit.semantifyr.verifier.FakeBackend
import hu.bme.mit.semantifyr.verifier.FakeConfig
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.testing.util.ParseHelper
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText

class GammaLibraryErrorTest {

    @TempDir
    private lateinit var temporaryDirectory: Path

    class Refusal(
        val predicate: String,
        val model: String,
        val case: String,
        val changes: Map<String, String>,
        val place: String,
    ) {
        override fun toString(): String {
            return "$predicate, ${changes.values.last().lines().first()}"
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["Machine.gamma", "System.gamma"])
    suspend fun `the models the refusals change are accepted`(model: String) {
        for (gammaVerificationCase in helper.discover(resources.resolve(model))) {
            helper.checkVerificationCase(frontend(), gammaVerificationCase, VerificationVerdict.Passed)
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusals")
    suspend fun `the library refuses a model at its Gamma element`(refusal: Refusal) {
        val source = refusal.changes.entries.fold(textOf(refusal.model)) { text, (original, replacement) ->
            assertThat(text).containsOnlyOnce(original)
            text.replace(original, replacement)
        }
        val gammaVerificationCase = casesOf(mapOf(refusal.model to source)).single {
            it.declaration.name == refusal.case
        }

        val exception = assertThrows<LocatedDiagnosticException> {
            frontend().verify(gammaVerificationCase)
        }

        val violation = (exception.diagnostics.single() as LocatedPatternViolation).violation as PatternViolation.ErrorPredicate
        assertThat(violation.definition.name).isEqualTo(refusal.predicate)
        assertThat(exception.message).startsWith("${refusal.model}:${lineOf(refusal.place, source)}: ")
    }

    @Test
    suspend fun `a refused element of an imported package is located in its own file`() {
        val machine = textOf("Machine.gamma").replace("transition from MainInitial to Idle", "transition from MainInitial to Idle [ count = 0 ]")
        val case = """
            package importing

            import machine

            verification case IdleReachable of Machine {
                EF state Main.Idle
            }
        """.trimIndent()

        val gammaVerificationCase = casesOf(mapOf("Machine.gamma" to machine, "Case.gamma" to case)).single {
            it.declaration.name == "IdleReachable"
        }

        val exception = assertThrows<LocatedDiagnosticException> {
            frontend().verify(gammaVerificationCase)
        }

        assertThat(exception.message).startsWith("Machine.gamma:${lineOf("[ count = 0 ]", machine)}: ")
    }

    @Test
    suspend fun `a warning of a library keeps the verdict and stands at its Gamma element`() {
        val libraryPath = helper.writeLibraryVariant(
            temporaryDirectory.resolve("library"),
            "Statecharts.semantifyr",
            "class InitialState : StateNode\n",
            """
                class InitialState : StateNode

                warning pred unguardedWork(transition: Transition) "This transition has no guard" {
                    trigger(transition, _)
                    !guard(transition, _)
                    RaiseEventAction(action)
                    Transition::actions(transition, action)
                }
            """.trimIndent() + "\n",
        )
        val source = textOf("Machine.gamma")

        val result = helper.checkVerificationCase(frontend(libraryPath), casesOf(mapOf("Machine.gamma" to source)).single(), VerificationVerdict.Passed)

        assertThat(result.outcome.report.warnings.single().location).isEqualTo("Machine.gamma:${lineOf("raise control.done", source)}")
    }

    private fun frontend(libraryPath: Path? = null): GammaFrontend {
        return helper.buildFrontend(
            portfolio = SingleBackendPortfolio(FakeBackend.verdict("fake", VerificationVerdict.Passed), FakeConfig()),
            outputDirectory = temporaryDirectory.resolve("artifacts"),
            libraryPath = libraryPath,
        )
    }

    // the validator is left out, as it already refuses some of the models
    private fun casesOf(sources: Map<String, String>): List<GammaVerificationCase> {
        val resourceSet = gammaInjector.getInstance(XtextResourceSet::class.java)
        val gammaPackages = sources.map { (file, source) ->
            parseHelper.parse(source, URI.createURI(file), resourceSet)
        }
        EcoreUtil.resolveAll(resourceSet)
        assertThat(
            resourceSet.resources.flatMap {
                it.errors
            },
        ).isEmpty()
        return gammaPackages.flatMap {
            gammaDiscoverer.discover(it)
        }
    }

    private fun lineOf(text: String, source: String): Int {
        return source.lines().indexOfFirst {
            text in it
        } + 1
    }

    private fun textOf(model: String): String {
        return resources.resolve(model).readText().replace("\r\n", "\n")
    }

    companion object {
        private val helper = GammaFrontendTestHelper()
        private val gammaInjector = GammaStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val parseHelper = gammaInjector.getInstance(object : Key<ParseHelper<GammaModelPackage>>() {})
        private val gammaDiscoverer = gammaInjector.getInstance(GammaVerificationCaseDiscoverer::class.java)
        private val resources = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "gamma", "GammaLibraryErrorTest")

        private const val START_WORKING = "transition from Idle to Working when control.start / raise control.done(count);"

        private val CLOCK_TICKS_AMONG_COMMANDS = mapOf(
            "    queue ticks (priority = 1, capacity = 1) {\n        ticker\n    }\n" to "",
            "control.any" to "control.any, ticker",
        )

        @JvmStatic
        fun refusals(): List<Refusal> {
            return listOf(
                machineRefusal("conditionalInitialTransition", "transition from MainInitial to Idle", "transition from MainInitial to Idle [ count = 0 ]"),
                machineRefusal("conditionalInitialTransition", "transition from MainInitial to Idle", "transition from MainInitial to Idle when control.start"),
                machineRefusal("initialTransitionToAHistoryNode", "transition from ProgressInitial to First", "transition from ProgressInitial to ProgressHistory"),
                machineRefusal("transitionToAnInitialNode", START_WORKING, "transition from Idle to MainInitial when control.start"),
                machineRefusal("historyWithoutOneTransition", "transition from ProgressHistory to Second", "", "shallow history ProgressHistory"),
                machineRefusal(
                    "historyWithoutOneTransition",
                    "transition from ProgressHistory to Second",
                    "transition from ProgressHistory to Second transition from ProgressHistory to First",
                    "shallow history ProgressHistory",
                ),
                machineRefusal("historyWithoutOneTransition", "transition from ProgressHistory to Second", "transition from ProgressHistory to Idle", "shallow history ProgressHistory"),
                machineRefusal("conditionalHistoryTransition", "transition from ProgressHistory to Second", "transition from ProgressHistory to Second when control.start"),
                machineRefusal("conditionalHistoryTransition", "transition from ProgressHistory to Second", "transition from ProgressHistory to Second [ count = 0 ]"),
                machineRefusal("conditionalHistoryTransition", "transition from ProgressHistory to Second", "transition from ProgressHistory to Second / count := 1;"),
                machineRefusal("transitionToATopLevelHistoryNode", START_WORKING, "transition from Idle to MainHistory when control.start"),
                machineRefusal(
                    "transitionToAnOrthogonalHistoryNode",
                    "transition from Idle to ProgressHistory when control.start",
                    "transition from Watching to ProgressHistory when control.start",
                ),
                Refusal(
                    "severalHistoryNodes",
                    "Machine.gamma",
                    "WorkingReachable",
                    mapOf(
                        "shallow history ProgressHistory" to "shallow history ProgressHistory shallow history SecondHistory",
                        "transition from ProgressHistory to Second" to "transition from ProgressHistory to Second transition from SecondHistory to Second",
                    ),
                    "region Progress",
                ),
                machineRefusal("mismatchedArguments", "control.done(count)", "control.done()"),
                machineRefusal("mismatchedArguments", "control.done(count)", "control.done(count, 1)"),
                Refusal(
                    "channelToItsOwnInstance",
                    "System.gamma",
                    "SystemRuns",
                    mapOf(
                        "    bind control -> buffered.control\n" to "",
                        "channel [ listener.control ]" to "channel [ buffered.control ]",
                    ),
                    "channel [",
                ),
                Refusal(
                    "nestedAsynchronousComposite",
                    "System.gamma",
                    "SystemRuns",
                    mapOf(
                        "verification case SystemRuns of System" to "async Outer {\n    component inner : System\n}\n\nverification case SystemRuns of Outer",
                    ),
                    "component inner : System",
                ),
                Refusal("environmentAndClockTicks", "System.gamma", "SystemRuns", CLOCK_TICKS_AMONG_COMMANDS, "component buffered : Buffered"),
                Refusal("environmentAndClockTicks", "System.gamma", "BufferedRuns", CLOCK_TICKS_AMONG_COMMANDS, "adapter Buffered"),
                Refusal(
                    "environmentAndOtherComponents",
                    "System.gamma",
                    "SystemRuns",
                    mapOf(
                        "    queue answers (priority = 3, capacity = 1) {\n        next.any\n    }\n" to "",
                        "control.any" to "control.any, next.any",
                    ),
                    "component buffered : Buffered",
                ),
                Refusal(
                    "environmentAndOtherComponents",
                    "System.gamma",
                    "SystemRuns",
                    mapOf(
                        "async System [\n    port control : provides Control\n" to "async System [\n    port control : provides Control,\n    port direct : provides Control\n",
                        "bind control -> buffered.control" to "bind control -> buffered.control bind direct -> listener.direct",
                    ),
                    "component listener : Listener",
                ),
            )
        }

        private fun machineRefusal(
            predicate: String,
            original: String,
            replacement: String,
            place: String = replacement,
        ): Refusal {
            return Refusal(predicate, "Machine.gamma", "WorkingReachable", mapOf(original to replacement), place)
        }
    }
}
