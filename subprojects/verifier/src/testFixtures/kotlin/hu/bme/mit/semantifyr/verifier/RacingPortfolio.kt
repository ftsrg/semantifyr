/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.executor.ConcurrencyGate
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.verifier.portfolio.PortfolioTask
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import kotlin.time.Clock

class RacingPortfolio(
    private val tasks: List<PortfolioTask<*>>,
) : VerificationPortfolio() {
    override val id: String = "racing"
    override val displayName: String = "racing"
    override val description: String = "test-only"
    override val legs = tasks.map {
        it.leg
    }

    override suspend fun verify(
        parentInjector: Injector,
        request: BackendVerificationRequest,
        gate: ConcurrencyGate,
        environment: ExecutionEnvironment,
        progress: ProgressContext,
        readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
    ): BackendVerificationResult {
        val outcome = firstDecisive(startCase(parentInjector, request, gate, environment, progress, readBack)) {
            legs(tasks)
        }
        return outcome.toBackendVerificationResult(Clock.System.now())
    }
}
