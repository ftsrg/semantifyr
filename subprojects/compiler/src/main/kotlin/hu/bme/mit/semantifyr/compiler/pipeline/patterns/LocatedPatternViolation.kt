/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic
import org.eclipse.emf.ecore.EObject

data class LocatedPatternViolation(
    val violation: PatternViolation,
    override val location: EObject,
    override val description: String,
) : LocatedDiagnostic
