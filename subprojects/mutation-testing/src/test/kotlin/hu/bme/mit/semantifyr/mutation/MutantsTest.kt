/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.witness.Fraction
import hu.bme.mit.semantifyr.backend.witness.InlinedWitness
import hu.bme.mit.semantifyr.backend.witness.WitnessState
import hu.bme.mit.semantifyr.backend.witness.WitnessStateValue
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.coverage.CaseMutation
import hu.bme.mit.semantifyr.coverage.recording.ScriptedPortfolio
import hu.bme.mit.semantifyr.coverage.recording.SmallLibrary
import hu.bme.mit.semantifyr.coverage.recording.scriptedResult
import hu.bme.mit.semantifyr.coverage.recording.verdictThenRounds
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

private const val GATE = "gates::library::Gate"
private const val GOAL = "gates::library::Goal"
private const val LOCK = "gates::library::Lock"
private const val COUNTER = "gates::library::Counter"

class MutantsTest {

    @TempDir
    lateinit var directory: Path

    private lateinit var gates: SmallLibrary

    @BeforeEach
    fun loadGates() {
        gates = gates(directory)
    }

    private suspend fun mutated(
        portfolio: ScriptedPortfolio,
        case: String = "GateReachesTheTop",
        folder: String = "alone",
        factory: SemantifyrVerifierFactory = mutating(MutationConfiguration()),
    ): CaseMutation {
        val library = SmallLibrary(directory.resolve(folder), "gates", gates.injector)
        val outcome = library.mutatingVerifier(portfolio, directory.resolve(folder), factory = factory).verify(library.case(case))
        return checkNotNull(mutationFileOrNull(outcome)).case
    }

    private fun mutating(configuration: MutationConfiguration): SemantifyrVerifierFactory {
        return MutationTestingVerifierFactory(gates.injector, configuration, SemantifyrVerifierFactory(gates.injector))
    }

    private fun failed(request: BackendVerificationRequest): BackendVerificationResult {
        check(request.inlinedOxsts.variables.isNotEmpty())
        return scriptedResult(VerificationVerdict.Failed)
    }

    private fun reachedByTheFirstOpenMutant(request: BackendVerificationRequest): BackendVerificationResult {
        val start = request.inlinedOxsts.initTransition.eAllOfType<AssignmentOperation>().first()
        val selector = (start.reference as ElementReference).element as VariableDeclaration
        val chosen = WitnessState(listOf(WitnessStateValue(selector, start.expression)), emptyList(), Fraction.ZERO)
        return scriptedResult(VerificationVerdict.Passed, InlinedWitness(chosen, emptyList(), request.inlinedOxsts))
    }

    @Test
    suspend fun `what the compiler decides has no mutant`() {
        val file = checkNotNull(mutationFileOrNull(gates.mutatingVerifier(verdictThenRounds(VerificationVerdict.Passed, ::failed), directory).verify(gates.case("GateReachesTheTop"))))

        assertThat(file.mutants.map { it.id }.filter { it.startsWith(COUNTER) }).containsExactly(
            "$COUNTER.main:3/removed",
            "$COUNTER.main:5/removed",
            "$COUNTER.add/removed-branch",
            "$COUNTER.add/removed-branch#2",
            "$COUNTER.add:1/removed",
            "$COUNTER.add:1/operator",
            "$COUNTER.add:2/removed",
        )
    }

    @Test
    suspend fun `neither what decides the kind of the property nor what only the trace reads is listed`() {
        val file = checkNotNull(mutationFileOrNull(gates.mutatingVerifier(verdictThenRounds(VerificationVerdict.Passed, ::failed), directory).verify(gates.case("LockTurns"))))

        val listed = file.mutants.map { it.id }.filter { it.startsWith(GOAL) || it.startsWith("$LOCK.is") }
        assertThat(listed).containsExactlyInAnyOrder(
            "$GOAL.isAlwaysReached/true",
            "$GOAL.isAlwaysReached/false",
            "$GOAL.isReached/false",
            "$LOCK.isOpen/true",
            "$LOCK.isOpen/false",
        )
    }

    @Test
    suspend fun `the rounds observe no property`() {
        val observed = mutableListOf<Int>()
        val portfolio = ScriptedPortfolio { run, request ->
            observed += request.transitionCallTraces.recordedProperties.size
            scriptedResult(
                if (run == 1) {
                    VerificationVerdict.Passed
                } else {
                    VerificationVerdict.Failed
                },
            )
        }

        mutated(portfolio, "LockTurns")

        assertThat(observed).containsExactly(2, 0)
    }

    @Test
    suspend fun `a mutant that only the trace meets is not contained, noticed before or not`() {
        for (configuration in listOf(MutationConfiguration(), MutationConfiguration(asksEveryCase = true))) {
            val factory = mutating(configuration)
            val portfolio = ScriptedPortfolio { run, _ ->
                scriptedResult(
                    if (run == 2) {
                        VerificationVerdict.Failed
                    } else {
                        VerificationVerdict.Passed
                    },
                )
            }

            val turning = mutated(portfolio, "LockTurns", "turns ${configuration.asksEveryCase}", factory)
            val resting = mutated(portfolio, "LockRests", "rests ${configuration.asksEveryCase}", factory)

            assertThat(turning.noticed).contains("$LOCK.isOpen/true")
            assertThat(resting.contained).isEmpty()
        }
    }

    @Test
    suspend fun `an undecided round notices nothing, and keeps what the rounds before it answered`() {
        val undecided = listOf(
            scriptedResult(VerificationVerdict.Inconclusive),
            scriptedResult(VerificationVerdict.Timeout),
            scriptedResult(VerificationVerdict.Errored),
            scriptedResult(VerificationVerdict.Failed).copy(isTrusted = false),
            scriptedResult(VerificationVerdict.Passed),
        )

        for ((index, answer) in undecided.withIndex()) {
            val portfolio = verdictThenRounds(
                VerificationVerdict.Passed,
                ::reachedByTheFirstOpenMutant,
                {
                    answer
                },
            )

            val mutation = mutated(portfolio, folder = "round $index")

            assertThat(mutation.noticed).isEmpty()
            assertThat(mutation.unnoticed).hasSize(1)
            assertThat(mutation.undecided).isEqualTo(mutation.contained - mutation.unnoticed)
        }
    }

    @Test
    suspend fun `a round that throws notices nothing`() {
        val mutation = mutated(
            verdictThenRounds(
                VerificationVerdict.Passed,
                {
                    error("broken")
                },
            ),
        )

        assertThat(mutation.undecided).isNotEmpty().isEqualTo(mutation.contained)
    }

    @Test
    suspend fun `a case that is not decided is asked about no mutant`() {
        val portfolio = verdictThenRounds(VerificationVerdict.Inconclusive)

        val outcome = gates.mutatingVerifier(portfolio, directory).verify(gates.case("GateReachesTheTop"))

        assertThat(portfolio.runs).isEqualTo(1)
        assertThat(mutationFileOrNull(outcome)).isNull()
    }

    @Test
    suspend fun `a noticed mutant leaves the run, unless every case is asked`() {
        fun portfolio(): ScriptedPortfolio {
            return ScriptedPortfolio { run, _ ->
                scriptedResult(
                    if (run == 1 || run == 3) {
                        VerificationVerdict.Passed
                    } else {
                        VerificationVerdict.Failed
                    },
                )
            }
        }
        suspend fun secondOf(configuration: MutationConfiguration): CaseMutation {
            val portfolio = portfolio()
            val factory = mutating(configuration)
            mutated(portfolio, folder = "first ${configuration.asksEveryCase}", factory = factory)
            return mutated(portfolio, folder = "second ${configuration.asksEveryCase}", factory = factory)
        }

        val leaving = secondOf(MutationConfiguration())
        val staying = secondOf(MutationConfiguration(asksEveryCase = true))

        assertThat(leaving.contained).contains("$GATE.raise:2/removed").isEqualTo(staying.contained)
        assertThat(leaving.noticed + leaving.unnoticed + leaving.undecided).isEmpty()
        assertThat(staying.noticed).isEqualTo(staying.contained)
    }

    @Test
    suspend fun `cases mutated side by side by one verifier do not mix`() {
        val names = listOf("GateReachesTheTop", "ValveFlows", "ChainFires")
        val portfolio = ScriptedPortfolio { _, request ->
            val isMutated = request.artifactOutputPath.startsWith(directory) && request.artifactOutputPath.toString().contains("round-")
            scriptedResult(
                if (isMutated) {
                    VerificationVerdict.Failed
                } else {
                    VerificationVerdict.Passed
                },
            )
        }
        val alone = names.associateWith {
            mutated(portfolio, it)
        }
        val verifier = gates.mutatingVerifier(portfolio, directory)

        val together = coroutineScope {
            names.map {
                async(Dispatchers.Default) {
                    // compilations of one context take turns
                    val case = SmallLibrary(directory.resolve(it), "gates", gates.injector).case(it)
                    it to checkNotNull(mutationFileOrNull(verifier.verify(case))).case
                }
            }.awaitAll()
        }

        assertThat(together.toMap()).isEqualTo(alone)
    }
}
