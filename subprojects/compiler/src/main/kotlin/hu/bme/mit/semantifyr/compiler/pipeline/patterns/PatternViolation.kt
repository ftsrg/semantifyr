/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration

sealed interface PatternViolation {

    data class ErrorPredicate(
        val definition: PatternDeclaration,
        val match: PatternMatch,
    ) : PatternViolation

    data class WarningPredicate(
        val definition: PatternDeclaration,
        val match: PatternMatch,
    ) : PatternViolation

    data class Multiplicity(
        val definition: FeatureDeclaration,
        val holder: Instance,
        val count: Int,
        val range: RangeEvaluation,
    ) : PatternViolation

}
