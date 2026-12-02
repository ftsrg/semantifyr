/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.instantiation

import hu.bme.mit.semantifyr.compiler.pipeline.inlining.InliningTestBase
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ParentInstantiationTest : InliningTestBase() {

    @Test
    fun `an instance placed through a containment has its holder as parent and a shared or global instance has none`() {
        val model = """
            package test::tree

            class Leaf

            class Branch {
                contains left: Leaf
                @Shared
                contains common: Leaf
            }

            global containment spare: Leaf

            class Case {
                contains branch: Branch
            }
        """.trimIndent()

        val parents = prepare("Case", model, OptimizationConfig.NONE) { prepared ->
            val parent = prepared.compilationInjector.getInstance(BuiltinSymbolResolver::class.java).anythingParent(prepared.inlinedOxsts)
            instancesBelow(prepared.rootInstance).associate { instance ->
                instance.name to instance.instancesAt(parent).map {
                    it.name
                }
            }
        }

        assertThat(parents).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "\$\$root" to emptyList(),
                "\$\$root\$\$branch" to listOf("\$\$root"),
                "\$\$root\$\$branch\$\$left" to listOf("\$\$root\$\$branch"),
                "\$\$root\$\$branch\$\$common" to emptyList(),
                "\$\$spare" to emptyList(),
            ),
        )
    }

    @Test
    fun `a binding reading self's parent refers to the holder`() {
        assertInlinedModel(
            "Case",
            """
                package test::bindings

                class Probe {
                    refers holder: Anything[0..1] = self.parent
                }

                class Case {
                    contains probe: Probe
                    var found: bool := false

                    redefine init {
                        inline if (probe.holder == self) {
                            found := true
                        }
                    }
                }
            """.trimIndent(),
            """
                init {
                    root.found := true
                }

                tran {
                }

                prop {
                    AG true
                }
            """,
        )
    }

    @Test
    fun `an instance of a class redefining parent placed through another containment than its opposite is a located compile error`() {
        val model = """
            package test::entry

            class Folder {
                contains files: File[0..*] opposite parent
                contains file: File subsets files
            }

            class File {
                redefine container parent: Folder opposite files
            }

            class Case {
                contains folder: Folder
                contains stray: File
            }
        """.trimIndent()

        val case = packageParseHelper.parse(model).classByName("Case").eObject()

        val exception = assertThrows<IllegalStateException> {
            prepare(case, OptimizationConfig.NONE) {
            }
        }

        val line = model.lines().indexOfFirst {
            "contains stray" in it
        } + 1
        assertThat(exception.message).matches(".+:$line: 'stray' cannot contain this instance, whose class redefines 'parent' as its container through 'files'")
    }

    private fun instancesBelow(instance: Instance): List<Instance> {
        return instance.children.flatMap {
            listOf(it) + instancesBelow(it)
        }
    }
}
