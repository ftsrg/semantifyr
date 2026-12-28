/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceNames
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VerificationCaseDeclaration
import hu.bme.mit.semantifyr.frontends.gamma.serialization.GammaNameMap
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.verifier.ReportWarning

class GammaDiagnosticRelocator(
    private val verificationCase: VerificationCaseDeclaration,
    private val nameMap: GammaNameMap,
) {

    fun relocate(exception: LocatedDiagnosticException): LocatedDiagnosticException {
        val message = exception.diagnostics.joinToString("\n") {
            "${locationOf(it.description)}: ${it.description}"
        }
        return LocatedDiagnosticException(exception.diagnostics, message)
    }

    fun relocate(warning: ReportWarning): ReportWarning {
        return warning.copy(location = locationOf(warning.description))
    }

    // the first instance a report names is what it is about, and the declaration it is located on may be of another package
    private fun locationOf(description: String): String {
        val names = INSTANCE_PATH.find(description)?.value.orEmpty().split('.').drop(1)
        val element = nameMap.resolvePrefix(verificationCase, names).lastOrNull() ?: verificationCase
        return SourceLocation.positionOf(element)
    }

    companion object {
        private val INSTANCE_PATH = Regex("""\b${InstanceNames.ROOT_FEATURE_NAME}(\.\w+)+""")
    }
}
