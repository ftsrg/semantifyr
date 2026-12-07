/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import com.google.inject.ImplementedBy
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio

@ImplementedBy(StandardPortfolioProvider::class)
interface PortfolioProvider {
    val portfolios: List<VerificationPortfolio>
    val defaultPortfolio: VerificationPortfolio

    fun byIdOrNull(id: String): VerificationPortfolio? {
        return portfolios.firstOrNull {
            it.id == id
        }
    }
}
