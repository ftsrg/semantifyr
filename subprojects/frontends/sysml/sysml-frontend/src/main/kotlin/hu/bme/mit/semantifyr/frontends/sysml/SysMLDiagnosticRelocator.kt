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
import org.eclipse.emf.ecore.EObject
import java.nio.file.Path

class SysMLDiagnosticRelocator(
    private val sourcePath: Path,
    private val qualifiedNameProvider: OxstsQualifiedNameProvider,
    private val elementsOf: (List<String>) -> List<SysMLElement?>,
) {

    fun relocate(exception: LocatedDiagnosticException): LocatedDiagnosticException {
        val qualifiedNames = exception.diagnostics.map {
            qualifiedNameProvider.getFullyQualifiedNameStringOrNull(it.location)
        }
        val names = qualifiedNames.filterNotNull().distinct()
        val elements = names.zip(elementsOf(names)).toMap()
        val message = exception.diagnostics.zip(qualifiedNames).joinToString("\n") { (diagnostic, qualifiedName) ->
            val element = qualifiedName?.let {
                elements[it]
            }
            "${locationTextOf(diagnostic.location, element)}: ${diagnostic.description}"
        }
        return LocatedDiagnosticException(exception.diagnostics, message)
    }

    private fun locationTextOf(
        location: EObject,
        element: SysMLElement?,
    ): String {
        if (element == null) {
            return SourceLocation.positionOf(location)
        }
        return "${element.document ?: sourcePath.fileName}: ${element.path}"
    }

}
