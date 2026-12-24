/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta

import hu.bme.mit.semantifyr.backend.BackendConfig
import hu.bme.mit.semantifyr.backend.SoundnessDirection

enum class ThetaConfig(
    override val id: String,
    override val soundness: SoundnessDirection,
    val parameters: String,
) : BackendConfig {
    CegarExpl(
        id = "cegar-expl",
        soundness = SoundnessDirection.Exact,
        parameters = "CEGAR --domain EXPL --flatten-depth 0 --refinement SEQ_ITP --maxenum 250 --initprec CTRL --stacktrace",
    ),
    CegarExplPredCombined(
        id = "cegar-expl-pred-combined",
        soundness = SoundnessDirection.Exact,
        parameters = "CEGAR --domain EXPL_PRED_COMBINED --flatten-depth 0 --autoexpl NEWOPERANDS --initprec CTRL --stacktrace",
    ),
    CegarPredCart(
        id = "cegar-pred-cart",
        soundness = SoundnessDirection.Exact,
        parameters = "CEGAR --domain PRED_CART --flatten-depth 0 --refinement SEQ_ITP --stacktrace",
    ),
    BoundedKInduction(
        id = "bounded-kinduction",
        soundness = SoundnessDirection.Exact,
        parameters = "BOUNDED --flatten-depth 0 --variant KINDUCTION --stacktrace",
    ),
    BoundedBmc(
        id = "bounded-bmc",
        soundness = SoundnessDirection.Exact,
        parameters = "BOUNDED --flatten-depth 0 --variant BMC --stacktrace",
    ),
    BoundedImc(
        id = "bounded-imc",
        soundness = SoundnessDirection.Exact,
        parameters = "BOUNDED --flatten-depth 0 --variant IMC --stacktrace",
    ),
    Ic3(
        id = "ic3",
        soundness = SoundnessDirection.Exact,
        parameters = "IC3 --flatten-depth 0 --stacktrace",
    ),

    // Horn solving reports a violation without a counterexample, so only a verdict that needs no witness is trusted
    Chc(
        id = "chc",
        soundness = SoundnessDirection.OverApproximating,
        parameters = "CHC --solver Z3:new --flatten-depth 0 --stacktrace",
    ),
    ;

    val unrollsLoops: Boolean
        get() = parameters.startsWith("CEGAR ")
}
