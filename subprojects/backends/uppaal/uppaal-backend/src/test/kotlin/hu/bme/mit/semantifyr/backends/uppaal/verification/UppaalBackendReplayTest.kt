/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.verification

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendTestModels
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.CapturedToolOutput
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.boolean
import hu.bme.mit.semantifyr.backend.enumeration
import hu.bme.mit.semantifyr.backend.integer
import hu.bme.mit.semantifyr.backend.witness.Fraction
import hu.bme.mit.semantifyr.backends.uppaal.ReplayingUppaalExecutor
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutionResult
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutionSpecification
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutor
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutorKey
import hu.bme.mit.semantifyr.backends.uppaal.trace.UppaalLogVerdictParser
import hu.bme.mit.semantifyr.compiler.pipeline.context.TransitionCallTraceMap
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.entry
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.io.path.Path

@InjectWithOxsts
class UppaalBackendReplayTest {

    @Inject
    private lateinit var models: BackendTestModels

    @Inject
    private lateinit var injector: Injector

    private fun cleanArtifactDirectory(case: String): Path {
        val directory = Path("build", "test-artifacts", "UppaalBackendReplayTest", case)
        directory.toFile().deleteRecursively()
        return directory
    }

    private suspend fun verify(
        case: String,
        inlinedOxsts: InlinedOxsts,
        transitionCallTraces: TransitionCallTraceMap,
        artifactDirectory: Path = cleanArtifactDirectory(case),
    ): BackendVerificationResult {
        val environment = ExecutionEnvironment.builder().put(UppaalExecutorKey) {
            ReplayingUppaalExecutor(case)
        }.build()
        val request = BackendVerificationRequest(inlinedOxsts, artifactDirectory, transitionCallTraces = transitionCallTraces)
        return UppaalBackend().verify(injector, UppaalConfig.Default, request, environment)
    }

    private suspend fun verifyFixture(file: String, className: String): BackendVerificationResult {
        val artifactDirectory = cleanArtifactDirectory(className)
        val compilation = models.compileFlattened(file, className, artifactDirectory)
        return verify(className, compilation.inlinedOxsts, compilation.transitionCallTraces, artifactDirectory)
    }

    @Test
    suspend fun `a holding invariant passes without a witness`() {
        val result = verifyFixture("control_flow", "ChoiceBound")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(result.inlinedWitness).isNull()
    }

    @Test
    suspend fun `a reached target passes with a witness ending in the target`() {
        val result = verifyFixture("control_flow", "ChoiceBranch1Reach")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(result.inlinedWitness!!.transitionStates.last().integer("\$\$root\$\$x")).isEqualTo(1)
    }

    @Test
    suspend fun `a clock trace states each step's exact elapsed time, a strict test's on a grid of one half`() {
        val result = verifyFixture("clocks", "ClockStrictTestDenseReach")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
        val witness = result.inlinedWitness!!
        assertThat(witness.initializedState.elapsed).isEqualTo(Fraction.ZERO)
        assertThat(
            witness.transitionStates.map {
                it.elapsed
            },
        ).containsExactly(Fraction.of(1, 2))
        assertThat(witness.transitionStates.single().boolean("\$\$root\$\$between")).isTrue()
    }

    @Test
    suspend fun `a clock trace states every kept clock's value after the step`() {
        val result = verifyFixture("clocks", "ClockZeroDelayAfterResetViolated")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        val states = result.inlinedWitness!!.transitionStates
        assertThat(
            states.map {
                it.elapsed
            },
        ).containsExactly(Fraction.of(1))
        assertThat(
            states.single().clockValues.associate {
                it.variable.name to it.value
            },
        ).containsExactly(
            entry("\$\$root\$\$lap", Fraction.ZERO),
            entry("\$\$root\$\$total", Fraction.of(1)),
        )
    }

    @Test
    suspend fun `a violated invariant fails with a witness through the violating states`() {
        val result = verify("CounterExceedsBound", models.parse(BackendTestModels.SATURATING_COUNTER_EXCEEDS_BOUND), TransitionCallTraceMap(emptyMap()))

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        val witness = result.inlinedWitness!!
        val states = listOf(witness.initializedState) + witness.transitionStates
        assertThat(
            states.map {
                it.integer("counter")
            },
        ).containsExactly(0, 1, 2)
    }

    @Test
    suspend fun `an unreachable target fails without a witness`() {
        val result = verify("UnreachableTarget", models.parse(BackendTestModels.UNREACHABLE_TARGET), TransitionCallTraceMap(emptyMap()))

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        assertThat(result.inlinedWitness).isNull()
    }

    @Test
    suspend fun `a witness's initialized state holds the value a variable was havoced to in init`() {
        val result = verifyFixture("initial_values", "UninitializedIntegerBound")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        assertThat(result.inlinedWitness!!.initializedState.integer("\$\$root\$\$x")).isNotEqualTo(0)
    }

    @Test
    suspend fun `a witness's initialized state holds the literal an enum variable was havoced to in init`() {
        val result = verifyFixture("initial_values", "UninitializedEnumBound")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        assertThat(result.inlinedWitness!!.initializedState.enumeration("\$\$root\$\$light")).isEqualTo("On")
    }

    @Test
    suspend fun `unsupported constructs are NotSupported with their source location`() {
        val result = verify(
            "RealVariable",
            models.parse(
                """
                    inlined oxsts of semantifyr::Anything
                    var ratio : real := 0.5
                    init {
                    }
                    tran {
                    }
                    prop {
                        AG true
                    }
                """,
            ),
            TransitionCallTraceMap(emptyMap()),
        )

        assertThat(result.verdict).isEqualTo(VerificationVerdict.NotSupported)
        assertThat(result.message).matches("uppaal:default does not support \\S+:2: variables of type real \\(ratio\\)")
    }

    @Test
    suspend fun `the over-approximation is NotSupported before dispatch on a havoc its candidates under-approximate`() {
        val artifactDirectory = cleanArtifactDirectory("OverApproximatedHavoc")
        val environment = ExecutionEnvironment.builder().put(UppaalExecutorKey) {
            ReplayingUppaalExecutor("OverApproximatedHavoc")
        }.build()
        val inlinedOxsts = models.parse(
            """
                inlined oxsts of semantifyr::Anything
                var havoced : int := 0
                var copy : int := 0
                init {
                }
                tran {
                    havoc(havoced)
                    copy := havoced + 1
                }
                prop {
                    AG copy < 5
                }
            """,
        )
        val request = BackendVerificationRequest(inlinedOxsts, artifactDirectory, transitionCallTraces = TransitionCallTraceMap(emptyMap()))

        val result = UppaalBackend().verify(injector, UppaalConfig.OverApproximation, request, environment)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.NotSupported)
        assertThat(result.message).matches("uppaal:over-approximation does not support \\S+:2: havoced integers read other than in comparisons with literals \\(havoced\\)")
    }

    @Test
    suspend fun `an assignment Uppaal stops on is NotSupported naming the variable`() {
        val result = verifyFixture("boundedness", "DoublingReachesNegative")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.NotSupported)
        assertThat(result.message).isEqualTo("uppaal:default does not support boundedness.semantifyr:54: an assignment of 1073741824 outside the declared range (\$\$root\$\$x)")
    }

    @Test
    suspend fun `a rejection of the model in the verifyta log errors the result with it`() {
        val executor = object : UppaalExecutor {
            override fun checkAvailability(): AvailabilityReport {
                return AvailabilityReport.Available
            }

            override suspend fun execute(uppaalExecutionSpecification: UppaalExecutionSpecification): UppaalExecutionResult {
                uppaalExecutionSpecification.logFile!!.writeText("[error] unknown identifier")
                return UppaalExecutionResult(1)
            }
        }
        val environment = ExecutionEnvironment.builder().put(UppaalExecutorKey) {
            executor
        }.build()
        val artifactDirectory = cleanArtifactDirectory("Rejected")
        val compilation = models.compileFlattened("control_flow", "ChoiceBound", artifactDirectory)
        val request = BackendVerificationRequest(compilation.inlinedOxsts, artifactDirectory, transitionCallTraces = compilation.transitionCallTraces)

        val result = UppaalBackend().verify(injector, UppaalConfig.Default, request, environment)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Errored)
        assertThat(result.message).isEqualTo("verifyta rejected the model: [error] unknown identifier")
    }

    @Test
    suspend fun `a run out of memory is Errored with verifyta's message`() {
        val result = verify(
            "OutOfMemory",
            models.parse(
                """
                    inlined oxsts of semantifyr::Anything
                    var first : int := 0
                    var second : int := 0
                    var third : int := 0
                    init {
                    }
                    tran {
                        choice {
                            if (first < 1000) {
                                first := first + 1
                            }
                        } or {
                            if (second < 1000) {
                                second := second + 1
                            }
                        } or {
                            if (third < 1000) {
                                third := third + 1
                            }
                        }
                    }
                    prop {
                        AG first >= 0
                    }
                """,
            ),
            TransitionCallTraceMap(emptyMap()),
        )

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Errored)
        val failure = UppaalLogVerdictParser().failureLineOf(CapturedToolOutput("uppaal", "OutOfMemory").lines("verifyta.out"))
        assertThat(failure).isNotNull()
        assertThat(result.message).contains(failure)
    }
}
