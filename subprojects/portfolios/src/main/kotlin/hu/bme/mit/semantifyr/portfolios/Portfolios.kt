/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio

object Portfolios {
    val SmartFull: VerificationPortfolio = SmartFullPortfolio()
    val AllAgree: VerificationPortfolio = AllAgreeFullPortfolio()
    val ThetaFull: VerificationPortfolio = ThetaFullPortfolio()
    val Default: VerificationPortfolio = SmartFull
}
