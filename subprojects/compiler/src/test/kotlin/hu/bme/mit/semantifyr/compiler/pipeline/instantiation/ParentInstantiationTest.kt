/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.instantiation

import hu.bme.mit.semantifyr.compiler.pipeline.inlining.InliningTestBase
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ParentInstantiationTest : InliningTestBase() {

    @Test
    fun `a contained instance holds its holder as parent and in every other opposite of its containment`() {
        val model = """
            package instantiation::tree

            class Leaf {
                container holder: Branch[0..1] opposite held
            }

            class Branch {
                contains left: Leaf
                contains held: Leaf opposite holder
            }

            class Case {
                contains branch: Branch {
                    contains extra: Leaf
                }
            }
        """.trimIndent()

        val (parents, holders) = prepare("Case", model, OptimizationConfig.NONE) { prepared ->
            val parent = prepared.compilationInjector.getInstance(BuiltinSymbolResolver::class.java).anythingParent(prepared.inlinedOxsts)
            val holder = prepared.inlinedOxsts.classDeclaration.eContainer().eAllOfType<FeatureDeclaration>().single {
                it.name == "holder"
            }
            val instances = prepared.rootInstance.treeSequence().drop(1).toList()
            listOf(parent, holder).map { feature ->
                instances.associate { instance ->
                    instance.name to instance.instancesAt(feature).map {
                        it.name
                    }
                }
            }
        }

        assertThat(parents).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "\$\$root" to emptyList(),
                "\$\$root\$\$branch" to listOf("\$\$root"),
                "\$\$root\$\$branch\$\$left" to listOf("\$\$root\$\$branch"),
                "\$\$root\$\$branch\$\$held" to listOf("\$\$root\$\$branch"),
                "\$\$root\$\$branch\$\$extra" to listOf("\$\$root\$\$branch"),
            ),
        )
        assertThat(holders).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "\$\$root" to emptyList(),
                "\$\$root\$\$branch" to emptyList(),
                "\$\$root\$\$branch\$\$left" to emptyList(),
                "\$\$root\$\$branch\$\$held" to listOf("\$\$root\$\$branch"),
                "\$\$root\$\$branch\$\$extra" to emptyList(),
            ),
        )
    }

}
