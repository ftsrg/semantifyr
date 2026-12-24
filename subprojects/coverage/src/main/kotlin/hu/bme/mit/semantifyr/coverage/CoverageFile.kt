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

    @SerialName("statement")
    Statement,

    @SerialName("shape")
    Shape,

    @SerialName("branch")
    Branch,
}

@Serializable
enum class ShapeAspect {
    @SerialName("content")
    Content,

    @SerialName("referrers")
    Referrers,

    @SerialName("holder")
    Holder,
}

object ShapeName {
    const val ABSENT = "absent"
    const val DEFAULT = "default"
    const val WRITTEN = "written"
    const val NONE = "none"
    const val ONE = "one"
    const val SEVERAL = "several"
}

data class ShapeFamily(
    val owner: String?,
    val aspect: ShapeAspect,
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
    val shapes: List<String> = emptyList(),
    val aspect: ShapeAspect = ShapeAspect.Content,
) {
    val family: ShapeFamily
        get() {
            return ShapeFamily(owner, aspect)
        }

    init {
        require((decidedAt != null) == (kind == ElementKind.Shape || kind == ElementKind.Branch)) {
            "Only a shape and a branch name the time at which they are decided: $id"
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
            ElementKind.Statement,
            -> true
            ElementKind.Shape,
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
data class Combination(
    val first: String,
    val second: String,
) {
    init {
        require(first < second) {
            "A combination names its shapes in order: $first, $second"
        }
    }

    companion object {
        fun of(shape: String, other: String): Combination {
            return Combination(minOf(shape, other), maxOf(shape, other))
        }
    }
}

@Serializable
data class Step(
    val statement: String,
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
    val combinations: Set<Combination>? = null,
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
