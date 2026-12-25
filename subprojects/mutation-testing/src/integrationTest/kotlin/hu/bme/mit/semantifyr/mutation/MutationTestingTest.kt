/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.coverage.CaseMutation
import hu.bme.mit.semantifyr.coverage.recording.LibraryCatalogueProvider
import hu.bme.mit.semantifyr.coverage.recording.RoundRunner
import hu.bme.mit.semantifyr.coverage.recording.Rounds
import hu.bme.mit.semantifyr.coverage.recording.createAssignment
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.assumePortfolioAvailable
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Path
import kotlin.time.Duration.Companion.minutes

private const val GATE = "gates::library::Gate"
private const val VALVE = "gates::library::Valve"
private const val CHAIN = "gates::library::Chain"
private const val WATCH = "gates::library::Watch"
private const val LOCK = "gates::library::Lock"
private const val GOAL = "gates::library::Goal"

class MutationTestingTest {

    @TempDir
    lateinit var directory: Path

    private val higher = listOf("$GATE.raise:1/true", "$GATE.raise:1/operator")

    private val lower = listOf("$GATE.main:1/removed", "$GATE.raise:1/false", "$GATE.raise:1/swapped", "$GATE.raise:2/removed", "$GATE.raise:2/operator")

    private suspend fun mutated(case: String, verdict: VerificationVerdict): CaseMutation {
        assumePortfolioAvailable(Portfolios.SmartFull)
        val gates = gates(directory)
        val outcome = gates.mutatingVerifier(Portfolios.SmartFull, directory, MutationConfiguration(swapsNeighbors = true)).verify(gates.case(case))
        assertThat(outcome.report.result.verdict).isEqualTo(verdict)
        val mutation = checkNotNull(mutationFileOrNull(outcome)).case
        assertThat(mutation.undecided).isEmpty()
        assertThat(mutation.noticed + mutation.unnoticed).isEqualTo(mutation.contained)
        return mutation
    }

    @ParameterizedTest
    @CsvSource(
        "GateReachesTheTop, Passed, lower",
        "GateStaysBelowTheTop, Passed, higher",
        "GateNeverReachesTheTop, Failed, lower",
        "GateLeavesTheTop, Failed, higher",
    )
    suspend fun `a mutant is noticed by the case whose verdict it changes, whatever the property and its verdict`(
        case: String,
        verdict: VerificationVerdict,
        noticed: String,
    ) {
        val (expectedNoticed, expectedUnnoticed) = if (noticed == "lower") {
            lower to higher
        } else {
            higher to lower
        }

        val mutation = mutated(case, verdict)

        assertThat(mutation.noticed).containsExactlyInAnyOrderElementsOf(expectedNoticed)
        assertThat(mutation.unnoticed).containsExactlyInAnyOrderElementsOf(expectedUnnoticed)
    }

    @Test
    suspend fun `a havoc, a branch, a neighbor, and a condition on a parameter have mutants`() {
        val mutation = mutated("ValveIsSeen", VerificationVerdict.Passed)

        assertThat(mutation.noticed).containsExactlyInAnyOrder(
            "$VALVE.init:1/removed",
            "$VALVE.main:1/removed-branch",
            "$VALVE.main:1/removed-branch#2",
            "$VALVE.main:2/false",
            "$VALVE.main:3/removed",
            "$VALVE.main:4/removed",
            "$VALVE.main:4/swapped",
            "$VALVE.isNeeded/false",
        )
        assertThat(mutation.unnoticed).containsExactlyInAnyOrder("$VALVE.main:2/true", "$VALVE.main:5/removed", "$VALVE.isNeeded/true")
    }

    @Test
    suspend fun `the optimizer keeps a mutant that reaches the property only through a condition`() {
        assertThat(mutated("ChainFires", VerificationVerdict.Passed).noticed).contains("$CHAIN.main:2/removed", "$CHAIN.main:3/removed")
    }

    @Test
    suspend fun `without an initial state a property over all states holds, and a state is not reached`() {
        val blocking = "$WATCH.init:1/true"

        assertThat(mutated("WatchRuns", VerificationVerdict.Passed).noticed).contains(blocking)
        assertThat(mutated("WatchAlwaysRuns", VerificationVerdict.Passed).unnoticed).contains(blocking)
    }

    @Test
    suspend fun `a condition that decides the kind of the property is told apart, and one below it has mutants`() {
        val mutation = mutated("GoalIsKept", VerificationVerdict.Passed)

        assertThat(mutation.notCompilable).containsExactly("$GOAL.isKept/true", "$GOAL.isKept/false")
        assertThat(mutation.noticed).containsExactly("$GOAL.isAlwaysReached/false", "$GOAL.isReached/false")
    }

    @Test
    suspend fun `what only the trace reads has no mutant, and a traced property that a transition reads has them`() {
        val mutation = mutated("LockTurns", VerificationVerdict.Passed)

        assertThat(mutation.contained).contains("$LOCK.isOpen/true").noneMatch {
            it.startsWith("$LOCK.isTurned")
        }
        assertThat(mutation.noticed).contains("$LOCK.isOpen/true")
    }

    @ParameterizedTest
    @CsvSource(
        "GateReachesTheTop, Passed",
        "GateStaysBelowTheTop, Passed",
        "GateNeverReachesTheTop, Failed",
        "GateLeavesTheTop, Failed",
        "ValveIsSeen, Passed",
        "ChainIsArmedFirst, Passed",
    )
    suspend fun `the model with every mutant has the library's verdict when none is chosen`(caseName: String, verdict: VerificationVerdict) {
        assumePortfolioAvailable(Portfolios.SmartFull)
        val gates = gates(directory)
        val case = gates.case(caseName)
        val catalogue = gates.injector.getInstance(LibraryCatalogueProvider::class.java).getCatalogue(case.classDeclaration.eResource().resourceSet)
        val mutants = gates.injector.getInstance(LibraryMutantsProvider::class.java).mutantsOf(catalogue, swapsNeighbors = true)
        val instrumenter = MutantInstrumenter(mutants, gates.injector.getInstance(BuiltinSymbolResolver::class.java))
        val runner = RoundRunner(gates.injector, Portfolios.SmartFull, ExecutionEnvironment.Empty, 5.minutes, OptimizationConfig.ALL)

        val round = runner.run(case, instrumenter, directory.resolve("unmutated"), ProgressContext.Silent) {
            UnmutatedRound(instrumenter)
        }

        assertThat(instrumenter.selectorValues).isNotEmpty()
        assertThat(round?.verdict).isEqualTo(verdict)
    }

    private class UnmutatedRound(
        private val instrumenter: MutantInstrumenter,
    ) : Rounds {
        var verdict: VerificationVerdict? = null

        override val isFinished: Boolean
            get() {
                return verdict != null
            }

        override fun prepare(inlinedOxsts: InlinedOxsts) {
            for (branch in inlinedOxsts.initTransition.branches) {
                branch.steps[0] = createAssignment(instrumenter.selector, OxstsFactory.createLiteralInteger(UNMUTATED))
            }
        }

        override fun settle(result: BackendVerificationResult): Boolean {
            verdict = result.verdict
            return true
        }
    }
}
