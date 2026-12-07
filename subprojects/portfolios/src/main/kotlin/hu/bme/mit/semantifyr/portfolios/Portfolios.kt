/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.backends.spin.verification.SpinConfig
import hu.bme.mit.semantifyr.backends.theta.ThetaConfig
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalConfig
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio

object Portfolios {
    val SmartFull: VerificationPortfolio = SmartFullPortfolio()
    val AllAgree: VerificationPortfolio = AllAgreeFullPortfolio()
    val Default: VerificationPortfolio = SmartFull

    val ThetaFull: VerificationPortfolio = ThetaFullPortfolio()
    val ThetaCegarExpl: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.CegarExpl)
    val ThetaCegarExplPredCombined: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.CegarExplPredCombined)
    val ThetaCegarPredCart: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.CegarPredCart)
    val ThetaBoundedKInduction: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.BoundedKInduction)
    val ThetaBoundedBmc: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.BoundedBmc)
    val ThetaBoundedImc: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.BoundedImc)
    val ThetaIc3: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.Ic3)
    val ThetaChc: VerificationPortfolio = SingleBackendPortfolio(Backends.Theta.backend, ThetaConfig.Chc)

    val UppaalDefault: VerificationPortfolio = SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.Default)
    val UppaalDepthFirst: VerificationPortfolio = SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.DepthFirst)
    val UppaalRandomDepthFirst: VerificationPortfolio = SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.RandomDepthFirst)
    val UppaalOverApproximation: VerificationPortfolio = SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.OverApproximation)
    val UppaalUnderApproximation: VerificationPortfolio = SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.UnderApproximation)
    val UppaalUnderApproximationLarge: VerificationPortfolio = SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.UnderApproximationLarge)
    val UppaalAggressiveInclusion: VerificationPortfolio = SingleBackendPortfolio(Backends.Uppaal.backend, UppaalConfig.AggressiveInclusion)

    val NuxmvIc3Invar: VerificationPortfolio = SingleBackendPortfolio(Backends.Nuxmv.backend, NuxmvConfig.Ic3Invar)
    val NuxmvKInductionInvar: VerificationPortfolio = SingleBackendPortfolio(Backends.Nuxmv.backend, NuxmvConfig.KInductionInvar)
    val NuxmvBddInvar: VerificationPortfolio = SingleBackendPortfolio(Backends.Nuxmv.backend, NuxmvConfig.BddInvar)

    val SpinExhaustiveDfs: VerificationPortfolio = SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.ExhaustiveDfs)
    val SpinExhaustiveBfs: VerificationPortfolio = SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.ExhaustiveBfs)
    val SpinSafeDfs: VerificationPortfolio = SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.SafeDfs)
    val SpinFastDfs: VerificationPortfolio = SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.FastDfs)
    val SpinCollapse: VerificationPortfolio = SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.Collapse)
    val SpinBitstate: VerificationPortfolio = SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.BitstateHashing)
    val SpinHashCompact: VerificationPortfolio = SingleBackendPortfolio(Backends.Spin.backend, SpinConfig.HashCompact)
}
