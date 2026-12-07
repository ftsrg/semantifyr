/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.benchmark

import kotlinx.serialization.Serializable
import java.util.Locale
import kotlin.math.sqrt

@Serializable
data class RatioOfMeans(
    val ratio: Double,
    val lower: Double?,
    val upper: Double?,
    val confidenceLevel: Double,
    val baselineCount: Int,
    val comparedCount: Int,
) {
    override fun toString(): String {
        val confidence = "%.0f%%".format(Locale.ROOT, confidenceLevel * 100)
        if (lower == null || upper == null) {
            return "%.3f, its %s interval unbounded".format(Locale.ROOT, ratio, confidence)
        }
        return "%.3f [%.3f, %.3f] at %s".format(Locale.ROOT, ratio, lower, upper, confidence)
    }
}

// Kalibera and Jones, Rigorous Benchmarking in Reasonable Time, section 10.1, https://doi.org/10.1145/2464157.2464160
fun ratioOfMeans(
    baseline: List<Double>,
    compared: List<Double>,
    confidenceLevel: Double = 0.95,
): RatioOfMeans {
    require(baseline.size >= 2 && compared.size >= 2) {
        "a ratio's interval needs two values on each side"
    }
    require(confidenceLevel > 0 && confidenceLevel < 1) {
        "a confidence level lies between 0 and 1"
    }
    val baselineMean = baseline.average()
    val comparedMean = compared.average()
    val baselineHalfWidth = halfWidth(baseline, confidenceLevel)
    val comparedHalfWidth = halfWidth(compared, confidenceLevel)
    val product = baselineMean * comparedMean
    val denominator = baselineMean * baselineMean - baselineHalfWidth * baselineHalfWidth
    val comparedTerm = comparedMean * comparedMean - comparedHalfWidth * comparedHalfWidth
    val discriminant = product * product - denominator * comparedTerm
    val ratio = comparedMean / baselineMean
    if (denominator <= 0) {
        return RatioOfMeans(ratio, null, null, confidenceLevel, baseline.size, compared.size)
    }
    return RatioOfMeans(
        ratio = ratio,
        lower = (product - sqrt(discriminant)) / denominator,
        upper = (product + sqrt(discriminant)) / denominator,
        confidenceLevel = confidenceLevel,
        baselineCount = baseline.size,
        comparedCount = compared.size,
    )
}

private fun halfWidth(values: List<Double>, confidenceLevel: Double): Double {
    val mean = values.average()
    val variance = values.sumOf {
        (it - mean) * (it - mean)
    } / (values.size - 1)
    val quantile = studentQuantile(1 - (1 - confidenceLevel) / 2, values.size - 1)
    return quantile * sqrt(variance / values.size)
}
