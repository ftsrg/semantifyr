/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.witness.Fraction
import hu.bme.mit.semantifyr.backend.witness.InlinedWitness
import hu.bme.mit.semantifyr.backend.witness.WitnessState
import hu.bme.mit.semantifyr.backend.witness.WitnessStateValue
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.fakeMetadata
import hu.bme.mit.semantifyr.verifier.portfolio.ConcurrencyGate
import hu.bme.mit.semantifyr.verifier.portfolio.PortfolioLeg
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio

class ScriptedPortfolio(
    private val answer: suspend (Int, BackendVerificationRequest) -> BackendVerificationResult,
) : VerificationPortfolio() {
    override val id = "scripted"
    override val displayName = "scripted"
    override val description = "test-only"
    override val legs = emptyList<PortfolioLeg<*>>()

    var runs = 0
        private set

    override fun availability(environment: ExecutionEnvironment): AvailabilityReport {
        return AvailabilityReport.Available
    }

    override suspend fun verify(
        parentInjector: Injector,
        request: BackendVerificationRequest,
        gate: ConcurrencyGate,
        environment: ExecutionEnvironment,
        progress: ProgressContext,
        readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
    ): BackendVerificationResult {
        runs++
        return answer(runs, request)
    }
}

fun scriptedResult(verdict: VerificationVerdict, witness: InlinedWitness? = null): BackendVerificationResult {
    return BackendVerificationResult(verdict, fakeMetadata("scripted"), inlinedWitness = witness)
}

fun verdictThenRounds(verdict: VerificationVerdict, vararg rounds: (BackendVerificationRequest) -> BackendVerificationResult): ScriptedPortfolio {
    return ScriptedPortfolio { run, request ->
        if (run == 1) {
            scriptedResult(verdict)
        } else {
            rounds[run - 2](request)
        }
    }
}

// a run that takes no branch of any operation
fun witnessWithoutBranches(request: BackendVerificationRequest): BackendVerificationResult {
    val inlinedOxsts = request.inlinedOxsts
    val raised = inlinedOxsts.mainTransition.branches.single().steps.filterIsInstance<AssignmentOperation>().filter {
        OxstsUtils.isConstantLiteralTrue(it.expression)
    }.map {
        val flag = (it.reference as ElementReference).element as VariableDeclaration
        WitnessStateValue(flag, OxstsFactory.createLiteralBoolean(true))
    }
    val start = WitnessState(emptyList(), emptyList(), Fraction.ZERO)
    return scriptedResult(VerificationVerdict.Passed, InlinedWitness(start, listOf(WitnessState(raised, emptyList(), Fraction.ZERO)), inlinedOxsts))
}
