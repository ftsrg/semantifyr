/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.utils.sourceError
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import tools.refinery.store.model.Model
import tools.refinery.store.query.ModelQueryAdapter

class RefineryModel(
    val instanceTree: InstanceTree,
    val model: Model,
    private val compiledPatterns: Map<PatternDefinition, CompiledPattern>,
) {

    private val nodes = HashMap<Instance, Int>()

    private val instances = mutableListOf<Instance>()

    val queryEngine = model.getAdapter(ModelQueryAdapter::class.java)

    val requestNode: Int

    init {
        for (instance in instanceTree.rootInstance.treeSequence()) {
            nodes[instance] = instances.size
            instances += instance
        }
        requestNode = instances.size
    }

    fun nodeOf(instance: Instance): Int {
        return nodes.getValue(instance)
    }

    fun instanceOf(node: Int): Instance {
        return instances[node]
    }

    fun compiledPatternOf(definition: PatternDefinition): CompiledPattern {
        return compiledPatterns[definition] ?: sourceError(definition, "Pattern '${definition.name}' is not among the patterns this compilation evaluates")
    }

}
