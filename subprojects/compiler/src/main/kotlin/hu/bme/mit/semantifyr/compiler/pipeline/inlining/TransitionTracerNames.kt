/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

object TransitionTracerNames {
    private const val TRACER_PREFIX = "__transition_tracer"
    private const val ARGUMENT_PREFIX = "__transition_argument"
    private const val PROPERTY_PREFIX = "__observed_property"

    fun tracerName(index: Int): String {
        return "$TRACER_PREFIX$index"
    }

    fun argumentName(tracerIndex: Int, parameterName: String): String {
        return "$ARGUMENT_PREFIX${tracerIndex}_$parameterName"
    }

    fun propertyName(index: Int, propertyName: String): String {
        return "$PROPERTY_PREFIX${index}_$propertyName"
    }

    // the name of a model's own variable starts with its instance's path
    fun isPropertyName(name: String): Boolean {
        return name.startsWith(PROPERTY_PREFIX)
    }
}
