/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class CoverageTime(
    val wireName: String,
) {
    @SerialName("static")
    Static("static"),

    @SerialName("compile-time")
    CompileTime("compile-time"),

    @SerialName("verification-time")
    VerificationTime("verification-time"),
}

@Serializable
enum class ElementKind {
    @SerialName("class")
    Class,

    @SerialName("feature")
    Feature,

    @SerialName("transition")
    Transition,

    @SerialName("property")
    Property,

    @SerialName("operation")
    Operation,

    @SerialName("feature-content")
    FeatureContent,

    @SerialName("branch")
    Branch,
}

@Serializable
enum class FeatureRelation {
    @SerialName("holds")
    Holds,

    @SerialName("referred-by")
    ReferredBy,

    @SerialName("held-by")
    HeldBy,
}

object FeatureContent {
    const val NOTHING = "nothing"
    const val INSTANCE = "instance"
    const val NOT_REDEFINED = "not redefined"
    const val REDEFINED = "redefined"
    const val NONE = "none"
    const val ONE = "one"
    const val SEVERAL = "several"
}

object BranchName {
    const val THEN = "then"
    const val ELSE = "else"
    const val AN_ELEMENT = "an element"
    const val FIRST_ELEMENT = "first element"
    const val LATER_ELEMENT = "later element"
}

data class FeatureContentFamily(
    val owner: String?,
    val relation: FeatureRelation,
)

@Serializable
data class LibraryElement(
    val id: String,
    val kind: ElementKind,
    val name: String,
    val file: String,
    val firstLine: Int,
    val lastLine: Int,
    val owner: String? = null,
    val decidedAt: CoverageTime? = null,
    val notMeasured: String? = null,
    val superclasses: List<String> = emptyList(),
    val featureContents: List<String> = emptyList(),
    val relation: FeatureRelation = FeatureRelation.Holds,
) {
    val family: FeatureContentFamily
        get() {
            return FeatureContentFamily(owner, relation)
        }

    init {
        require((decidedAt != null) == (kind == ElementKind.FeatureContent || kind == ElementKind.Branch)) {
            "Only a feature content and a branch name the time at which they are decided: $id"
        }
    }

    fun countsAt(time: CoverageTime): Boolean {
        if (notMeasured != null) {
            return false
        }
        return when (kind) {
            ElementKind.Class,
            ElementKind.Feature,
            ElementKind.Property,
            -> time != CoverageTime.VerificationTime
            ElementKind.Transition,
            ElementKind.Operation,
            -> true
            ElementKind.FeatureContent,
            ElementKind.Branch,
            -> time == decidedAt
        }
    }
}

@Serializable
data class LibraryFile(
    val path: String,
    val hash: String,
)

@Serializable
data class Library(
    val fingerprint: String,
    val files: List<LibraryFile>,
    val elements: List<LibraryElement>,
)

@Serializable
data class FeaturePair(
    val first: String,
    val second: String,
) {
    init {
        require(first < second) {
            "A feature pair names its contents in order: $first, $second"
        }
    }

    companion object {
        fun of(content: String, other: String): FeaturePair {
            return FeaturePair(minOf(content, other), maxOf(content, other))
        }
    }
}

@Serializable
data class Step(
    val operation: String,
    val next: String,
)

@Serializable
data class StepCoverage(
    val possible: Set<Step>,
    val covered: Set<Step>,
    val unknown: Set<Step> = emptySet(),
)

@Serializable
data class CaseCoverage(
    val name: String,
    val model: String,
    val covered: Map<CoverageTime, Set<String>>,
    val unknown: Set<String> = emptySet(),
    val featurePairs: Set<FeaturePair>? = null,
    val steps: StepCoverage? = null,
)

@Serializable
data class CoverageFile(
    val version: Int,
    val library: Library,
    val case: CaseCoverage,
) {
    constructor(library: Library, case: CaseCoverage) : this(COVERAGE_FILE_VERSION, library, case)
}
