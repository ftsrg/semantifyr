/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler

import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import org.eclipse.emf.ecore.EObject

interface LocatedDiagnostic {
    val location: EObject
    val description: String

    val text: String
        get() = "${SourceLocation.prefixFor(location)}$description"
}

class LocatedDiagnosticException(
    val diagnostics: List<LocatedDiagnostic>,
    message: String = diagnostics.joinToString("\n") {
        it.text
    },
) : RuntimeException(message)
