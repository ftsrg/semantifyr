/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLElement
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.verifier.ReportWarning
import java.nio.file.Path

class SysMLDiagnosticRelocator(
    private val sourcePath: Path,
    private val qualifiedNameProvider: OxstsQualifiedNameProvider,
    private val elementsOf: (List<String>) -> List<SysMLElement?>,
) {

    fun relocate(exception: LocatedDiagnosticException): LocatedDiagnosticException {
        val locations = locationsOf(
            exception.diagnostics.map {
                qualifiedNameProvider.getFullyQualifiedNameStringOrNull(it.location)
            },
        )
        val message = exception.diagnostics.zip(locations).joinToString("\n") { (diagnostic, location) ->
            "${location ?: SourceLocation.positionOf(diagnostic.location)}: ${diagnostic.description}"
        }
        return LocatedDiagnosticException(exception.diagnostics, message)
    }

    fun relocate(warnings: List<ReportWarning>): List<ReportWarning> {
        val locations = locationsOf(
            warnings.map {
                it.qualifiedName
            },
        )
        return warnings.zip(locations) { warning, location ->
            warning.copy(location = location ?: warning.location)
        }
    }

    private fun locationsOf(qualifiedNames: List<String?>): List<String?> {
        val names = qualifiedNames.filterNotNull().distinct()
        val elements = names.zip(elementsOf(names)).toMap()
        return qualifiedNames.map { name ->
            elements[name]?.let {
                "${it.document ?: sourcePath.fileName}: ${it.path}"
            }
        }
    }

}
