/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.google.inject.AbstractModule
import com.google.inject.TypeLiteral
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio

class PortfoliosModule(
    private val portfolios: List<VerificationPortfolio>,
    private val defaultPortfolio: VerificationPortfolio,
) : AbstractModule() {
    override fun configure() {
        bind(object : TypeLiteral<List<@JvmSuppressWildcards VerificationPortfolio>>() {}).toInstance(portfolios)
        bind(VerificationPortfolio::class.java).toInstance(defaultPortfolio)
    }
}
