/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.transformation

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

fun usedEnums(inlinedOxsts: InlinedOxsts): List<EnumDeclaration> {
    return inlinedOxsts.eAllContents().asSequence().mapNotNull {
        when (it) {
            is VariableDeclaration -> it.typeSpecification?.domain
            is ElementReference -> it.element?.eContainer()
            else -> null
        }
    }.filterIsInstance<EnumDeclaration>().distinct().toList()
}
