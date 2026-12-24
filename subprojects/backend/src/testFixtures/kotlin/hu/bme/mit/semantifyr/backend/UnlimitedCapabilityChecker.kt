/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend

import org.eclipse.emf.ecore.EObject

object UnlimitedCapabilityChecker : BackendCapabilityChecker() {
    override fun describeUnsupported(element: EObject): String? {
        return null
    }
}
