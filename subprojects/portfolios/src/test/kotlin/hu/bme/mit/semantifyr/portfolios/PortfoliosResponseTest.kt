/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PortfoliosResponseTest {

    private val environment = ExecutionEnvironment.builder().build()

    private val withoutBackend = AllAgreeFullPortfolio(
        theta = PassingBackend("theta", UnavailableKey),
        nuxmv = PassingBackend("nuxmv", UnavailableKey),
        uppaal = PassingBackend("uppaal", UnavailableKey),
        spin = PassingBackend("spin", OtherUnavailableKey),
    )

    private val available = SingleBackendPortfolio(PassingBackend("nuxmv"), NuxmvConfig.Ic3Invar)

    @Test
    fun `a portfolio no backend of which can run carries the reason and the install hints of its availability`() {
        val availability = withoutBackend.availability(environment) as AvailabilityReport.Unavailable

        val response = PortfoliosResponse.of(listOf(withoutBackend), withoutBackend, environment)

        assertThat(availability.hints).isNotEmpty
        assertThat(response.portfolios.single().unavailable).isEqualTo(PortfolioUnavailability(availability.reason, availability.hints))
    }

    @Test
    fun `an available portfolio carries no unavailability`() {
        val response = PortfoliosResponse.of(listOf(available), available, environment)

        assertThat(response.portfolios.single().unavailable).isNull()
    }

    @Test
    fun `a portfolio over several backends is combined and names them, one over a single backend is not`() {
        val response = PortfoliosResponse.of(listOf(withoutBackend, available), available, environment)

        val (combined, single) = response.portfolios
        assertThat(combined.combined).isTrue()
        assertThat(
            combined.backends.map {
                it.id
            },
        ).containsExactly("theta", "nuxmv", "spin", "uppaal")
        assertThat(single.combined).isFalse()
        assertThat(single.backends).containsExactly(BackendInfo(Backends.Nuxmv.id, Backends.Nuxmv.backend.displayName))
        assertThat(response.defaultPortfolio).isEqualTo(available.id)
    }

    @Test
    fun `each leg carries its backend, configuration and soundness`() {
        val response = PortfoliosResponse.of(listOf(available), available, environment)

        assertThat(response.portfolios.single().legs).containsExactly(
            LegInfo(BackendInfo("nuxmv", "nuxmv"), NuxmvConfig.Ic3Invar.id, NuxmvConfig.Ic3Invar.soundness),
        )
    }
}
