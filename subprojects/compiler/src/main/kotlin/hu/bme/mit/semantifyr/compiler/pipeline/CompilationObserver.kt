/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline

import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration

interface CompilationObserver {

    fun instantiated(context: InstantiatedCompilationContext, evaluatorProvider: CompileTimeExpressionEvaluatorProvider) {
    }

    // the body is a copy nothing has read yet, so an observer may still add steps to it
    fun transitionInlined(
        transition: TransitionDeclaration,
        container: Instance,
        body: Operation,
    ) {
    }

    fun propertyInlined(property: PropertyDeclaration) {
    }

    fun conditionDecided(operation: InlineIfOperation, isTaken: Boolean) {
    }

    // as with a transition, an observer may still add steps to the bodies
    fun loopUnrolled(operation: InlineForOperation, bodies: List<Operation>) {
    }

    fun compiled() {
    }

    object None : CompilationObserver

}
