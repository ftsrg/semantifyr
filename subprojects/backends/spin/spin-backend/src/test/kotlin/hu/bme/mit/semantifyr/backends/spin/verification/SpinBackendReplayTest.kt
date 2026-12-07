/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.verification

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendTestModels
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.boolean
import hu.bme.mit.semantifyr.backend.enumeration
import hu.bme.mit.semantifyr.backend.integer
import hu.bme.mit.semantifyr.backend.witness.Fraction
import hu.bme.mit.semantifyr.backends.spin.ReplayingSpinExecutor
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutionResult
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutionSpecification
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutor
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutorKey
import hu.bme.mit.semantifyr.backends.spin.executor.SpinReplaySpecification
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
import kotlin.io.path.readText

@InjectWithOxsts
class SpinBackendReplayTest {

    @Inject
    private lateinit var models: BackendTestModels

    @Inject
    private lateinit var injector: Injector

    private fun cleanArtifactDirectory(case: String): Path {
        val directory = Path("build", "test-artifacts", "SpinBackendReplayTest", case)
        directory.toFile().deleteRecursively()
        return directory
    }

    private suspend fun verify(
        case: String,
        inlinedOxsts: InlinedOxsts,
        transitionCallTraces: TransitionCallTraceMap,
        artifactDirectory: Path = cleanArtifactDirectory(case),
        executor: SpinExecutor = ReplayingSpinExecutor(case),
        config: SpinConfig = SpinConfig.SafeDfs,
    ): BackendVerificationResult {
        val environment = ExecutionEnvironment.builder().put(SpinExecutorKey) {
            executor
        }.build()
        val request = BackendVerificationRequest(inlinedOxsts, artifactDirectory, transitionCallTraces = transitionCallTraces)
        return SpinBackend().verify(injector, config, request, environment)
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
    suspend fun `unchanged values carry over from the declarations and the previous state`() {
        val result = verify("OneOfSeveralChanges", models.parse(BackendTestModels.SATURATING_ONE_OF_SEVERAL_CHANGES), TransitionCallTraceMap(emptyMap()))

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        val witness = result.inlinedWitness!!
        val states = listOf(witness.initializedState) + witness.transitionStates
        assertThat(
            states.map {
                it.integer("counter")
            },
        ).containsExactly(0, 1, 2)
        assertThat(
            states.map {
                it.integer("unchanged")
            },
        ).containsExactly(5, 5, 5)
        assertThat(
            states.map {
                it.boolean("flag")
            },
        ).containsExactly(true, true, true)
    }

    @Test
    suspend fun `an unreachable target fails without a witness`() {
        val result = verify("UnreachableTarget", models.parse(BackendTestModels.UNREACHABLE_TARGET), TransitionCallTraceMap(emptyMap()))

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        assertThat(result.inlinedWitness).isNull()
    }

    private fun mergeLimitModel(): InlinedOxsts {
        val padding = (1..150).flatMap {
            listOf(
                "filler := filler + 1",
                "filler := filler - 1",
            )
        }.joinToString("\n" + " ".repeat(20))
        return models.parse(
            """
                inlined oxsts of semantifyr::Anything
                var counter : int := 0
                var filler : int := 0
                init {
                }
                tran {
                    assume(counter < 2)
                    $padding
                    counter := counter + 1
                }
                prop {
                    AG counter < 2
                }
            """,
        )
    }

    @Test
    suspend fun `a step too long for statement merging is searched again without merging`() {
        val result = verify("MergeLimit", mergeLimitModel(), TransitionCallTraceMap(emptyMap()))

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        val witness = result.inlinedWitness!!
        val states = listOf(witness.initializedState) + witness.transitionStates
        assertThat(
            states.map {
                it.integer("counter")
            },
        ).containsExactly(0, 1, 2)
        assertThat(Path("build", "test-artifacts", "SpinBackendReplayTest", "MergeLimit", "spin.out").readText()).contains("merge requires more than 256 bups")
    }

    @Test
    suspend fun `each Spin run writes its errors to a file of its own`() {
        val errorFiles = mutableListOf<String>()
        val replaying = ReplayingSpinExecutor("MergeLimit")
        val executor = object : SpinExecutor by replaying {
            override suspend fun execute(specification: SpinExecutionSpecification): SpinExecutionResult {
                errorFiles += specification.errorFile!!.name
                return replaying.execute(specification)
            }

            override suspend fun replayTrail(specification: SpinReplaySpecification): SpinExecutionResult {
                errorFiles += specification.errorFile!!.name
                return replaying.replayTrail(specification)
            }
        }

        verify("MergeLimit", mergeLimitModel(), TransitionCallTraceMap(emptyMap()), cleanArtifactDirectory("MergeLimitErrorFiles"), executor)

        assertThat(errorFiles).containsExactly("spin.err", "spin-unmerged.err", "spin-replay.err")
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
        assertThat(result.message).matches("spin:safe-dfs does not support \\S+:2: variables of type real \\(ratio\\); \\S+:2: real literals")
    }

    @Test
    suspend fun `an unbounded array names its declaration once for all its slots`() {
        val artifactDirectory = cleanArtifactDirectory("UnboundedArraySlots")
        val compilation = models.compileFlattened("arrays", "ArraySlotIndependenceReach", artifactDirectory)
        val environment = ExecutionEnvironment.builder().put(SpinExecutorKey) {
            ReplayingSpinExecutor("UnboundedArraySlots")
        }.build()
        val request = BackendVerificationRequest(compilation.inlinedOxsts, artifactDirectory, compilation.flatteningInfo, compilation.transitionCallTraces)
        val result = SpinBackend().verify(injector, SpinConfig.SafeDfs, request, environment)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.NotSupported)
        assertThat(result.message).matches("spin:safe-dfs does not support arrays.semantifyr:\\d+: unbounded integer variables \\(slots\\)")
    }

    @Test
    suspend fun `a clock trace states every kept clock's value after the step and the whole delays that passed`() {
        val result = verifyFixture("clocks", "ClockZeroDelayAfterResetViolated")

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        val states = result.inlinedWitness!!.transitionStates
        assertThat(
            states.last().clockValues.associate {
                it.variable.name to it.value
            },
        ).containsExactly(
            entry("\$\$root\$\$lap", Fraction.ZERO),
            entry("\$\$root\$\$total", Fraction.of(1)),
        )
        assertThat(
            states.fold(Fraction.ZERO) { sum, state ->
                sum + state.elapsed
            },
        ).isEqualTo(Fraction.of(1))
    }

    @Test
    suspend fun `a rejection of the model in the Spin log errors the result with it`() {
        val executor = object : SpinExecutor {
            override fun checkAvailability(): AvailabilityReport {
                return AvailabilityReport.Available
            }

            override suspend fun execute(specification: SpinExecutionSpecification): SpinExecutionResult {
                specification.logFile!!.writeText("spin: model.pml:3, Error: syntax error")
                return SpinExecutionResult(0)
            }

            override suspend fun replayTrail(specification: SpinReplaySpecification): SpinExecutionResult {
                error("a rejected model has no trail")
            }
        }
        val environment = ExecutionEnvironment.builder().put(SpinExecutorKey) {
            executor
        }.build()
        val artifactDirectory = cleanArtifactDirectory("Rejected")
        val compilation = models.compileFlattened("control_flow", "ChoiceBound", artifactDirectory)
        val request = BackendVerificationRequest(compilation.inlinedOxsts, artifactDirectory, transitionCallTraces = compilation.transitionCallTraces)

        val result = SpinBackend().verify(injector, SpinConfig.SafeDfs, request, environment)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Errored)
        assertThat(result.message).isEqualTo("Spin rejected the model: spin: model.pml:3, Error: syntax error")
    }

    @Test
    suspend fun `a search pan stops at its memory bound is Errored with pan's message`() {
        val memoryBound = SpinConfig.SafeDfs.copy(extraArguments = SpinConfig.SafeDfs.extraArguments + "-DMEMLIM=1")

        val result = verify("MemoryBound", models.parse(BackendTestModels.UNREACHABLE_TARGET), TransitionCallTraceMap(emptyMap()), config = memoryBound)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Errored)
        assertThat(result.message).endsWith("Spin exited with code 0: pan: reached -DMEMLIM bound")
    }
}
