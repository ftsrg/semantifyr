/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class RefineryModelTest {

    @Test
    fun `instances are numbered in tree order, and the request node is none of theirs`() {
        val tree = mock<InstanceTree>()
        val root = Instance(mock(), parent = null, tree = tree)
        val first = Instance(mock(), parent = root, tree = tree)
        Instance(mock(), parent = first, tree = tree)
        Instance(mock(), parent = root, tree = tree)
        whenever(tree.rootInstance).thenReturn(root)
        val instances = root.treeSequence().toList()

        val model = RefineryModel(tree, mock(), emptyMap())
        val nodes = instances.map {
            model.nodeOf(it)
        }
        val numbered = nodes.map {
            model.instanceOf(it)
        }

        assertThat(nodes).isEqualTo(instances.indices.toList())
        assertThat(numbered).isEqualTo(instances)
        assertThat(model.requestNode).isNotIn(nodes)
    }

}
