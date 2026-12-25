/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.benchmark.Repetition
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationPreset
import hu.bme.mit.semantifyr.verifier.VerificationResult
import hu.bme.mit.semantifyr.verifier.discovery.ManifestVerdict
import kotlinx.serialization.Serializable

@Serializable
sealed interface Cell {
    val model: String
    val size: Int?
}

@Serializable
data class FrontendCell(
    override val model: String,
    override val size: Int?,
) : Cell

@Serializable
data class VerificationCell(
    override val model: String,
    override val size: Int?,
    val case: String,
    val expectedVerdict: ManifestVerdict,
    val optimization: OptimizationPreset,
    val backend: String,
) : Cell

@Serializable
data class VariantCell(
    val library: String,
    val verification: VerificationCell,
) : Cell {
    override val model: String
        get() {
            return verification.model
        }

    override val size: Int?
        get() {
            return verification.size
        }
}

enum class Outcome {
    Decided,
    Refused,
    Undecided,
    Cut,
    Failed,
}

fun outcomeOf(repetition: Repetition<VerificationResult?>): Outcome {
    val call = repetition.measuredCall ?: return Outcome.Failed
    if (call.processes.single().terminationReason != null) {
        return Outcome.Cut
    }
    val result = call.result ?: return Outcome.Failed
    return when (result.verdict) {
        VerificationVerdict.Passed, VerificationVerdict.Failed -> {
            if (result.isTrusted) {
                Outcome.Decided
            } else {
                Outcome.Undecided
            }
        }
        VerificationVerdict.NotSupported -> Outcome.Refused
        VerificationVerdict.Inconclusive -> Outcome.Undecided
        VerificationVerdict.Timeout -> Outcome.Cut
        VerificationVerdict.Errored -> Outcome.Failed
    }
}
