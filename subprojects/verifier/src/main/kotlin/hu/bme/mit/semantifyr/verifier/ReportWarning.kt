/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier

import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import kotlinx.serialization.Serializable

@Serializable
data class ReportWarning(
    val description: String,
    val location: String,
    val qualifiedName: String?,
) {
    val text: String
        get() = "$location: $description"

    companion object {
        @JvmStatic
        fun of(
            diagnostic: LocatedDiagnostic,
            qualifiedNameProvider: OxstsQualifiedNameProvider,
        ): ReportWarning {
            return ReportWarning(
                description = diagnostic.description,
                location = SourceLocation.positionOf(diagnostic.location),
                qualifiedName = qualifiedNameProvider.getFullyQualifiedNameStringOrNull(diagnostic.location),
            )
        }
    }
}
