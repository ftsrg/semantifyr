/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.expression

import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration

interface CallableEvaluation : ExpressionEvaluation {

    val parameters: List<ParameterDeclaration>

    fun apply(
        arguments: List<ExpressionEvaluation>,
        call: CallSuffixExpression,
    ): ExpressionEvaluation

}
