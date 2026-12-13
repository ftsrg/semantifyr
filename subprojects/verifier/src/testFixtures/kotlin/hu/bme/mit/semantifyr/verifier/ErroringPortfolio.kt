/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.verifier.portfolio.ConcurrencyGate
import hu.bme.mit.semantifyr.verifier.portfolio.PortfolioLeg
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.util.concurrent.atomic.AtomicInteger

class ErroringPortfolio(
    override val id: String = "erroring",
    private val availability: AvailabilityReport = AvailabilityReport.Available,
) : VerificationPortfolio() {
    override val displayName: String = id
    override val description: String = "test-only"
    override val legs: List<PortfolioLeg<*>> = emptyList()

    val invocations = AtomicInteger(0)

    override fun availability(environment: ExecutionEnvironment): AvailabilityReport {
        return availability
    }

    override suspend fun verify(
        parentInjector: Injector,
        request: BackendVerificationRequest,
        gate: ConcurrencyGate,
        environment: ExecutionEnvironment,
        progress: ProgressContext,
        readBack: suspend (BackendVerificationResult) -> BackendVerificationResult,
    ): BackendVerificationResult {
        invocations.incrementAndGet()
        error("ErroringPortfolio.verify was called but should not have been")
    }
}
