/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import com.google.inject.Singleton

@Singleton
class StandardPortfolioProvider : PortfolioProvider {
    override val portfolios = listOf(
        Portfolios.SmartFull,
        Portfolios.AllAgree,
        Portfolios.ThetaFull,
        Portfolios.ThetaCegarExpl,
        Portfolios.ThetaCegarExplPredCombined,
        Portfolios.ThetaCegarPredCart,
        Portfolios.ThetaBoundedKInduction,
        Portfolios.ThetaBoundedBmc,
        Portfolios.ThetaBoundedImc,
        Portfolios.ThetaIc3,
        Portfolios.ThetaChc,
        Portfolios.UppaalDefault,
        Portfolios.UppaalDepthFirst,
        Portfolios.UppaalRandomDepthFirst,
        Portfolios.UppaalOverApproximation,
        Portfolios.UppaalUnderApproximation,
        Portfolios.UppaalUnderApproximationLarge,
        Portfolios.UppaalAggressiveInclusion,
        Portfolios.NuxmvIc3Invar,
        Portfolios.NuxmvKInductionInvar,
        Portfolios.NuxmvBddInvar,
        Portfolios.SpinExhaustiveDfs,
        Portfolios.SpinExhaustiveBfs,
        Portfolios.SpinSafeDfs,
        Portfolios.SpinFastDfs,
        Portfolios.SpinCollapse,
        Portfolios.SpinBitstate,
        Portfolios.SpinHashCompact,
    )

    override val defaultPortfolio = Portfolios.Default
}
