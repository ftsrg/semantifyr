/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PortfoliosTest {

    @Test
    fun `every portfolio lists its legs`() {
        for (portfolio in StandardPortfolioProvider().portfolios) {
            assertThat(portfolio.legs).describedAs(portfolio.id).isNotEmpty
        }
    }

    @Test
    fun `every backend a portfolio runs is registered`() {
        for (portfolio in StandardPortfolioProvider().portfolios) {
            val backendIds = portfolio.legs.map {
                it.backend.id
            }
            assertThat(
                Backends.of(portfolio).map {
                    it.id
                },
            ).describedAs(portfolio.id).containsExactlyInAnyOrderElementsOf(backendIds.distinct())
        }
    }

    @Test
    fun `a single-backend portfolio is named and described by its backend's display name and its configuration`() {
        val portfolio = StandardPortfolioProvider().byIdOrNull("nuxmv-ic3-invar")

        assertThat(portfolio?.displayName).isEqualTo("nuXmv ic3-invar")
        assertThat(portfolio?.description).isEqualTo("Runs the ic3-invar configuration of nuXmv alone.")
    }
}
