/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.utils

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance

fun Instance.parentSequence(): Sequence<Instance> {
    return generateSequence(this) {
        it.parent
    }
}

fun Instance.pathFromRoot(): List<Instance> {
    return parentSequence().toList().asReversed().drop(1)
}

fun Instance.treeSequence(): Sequence<Instance> {
    return sequence {
        val queue = ArrayDeque<Instance>()
        queue += this@treeSequence
        while (queue.isNotEmpty()) {
            val instance = queue.removeFirst()
            queue += instance.children
            yield(instance)
        }
    }
}
