/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.flattening

import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class LocalVariableFlatteningTest : FlatteningTestBase() {

    @Test
    fun `a local variable keeps its initializer and is not havoced`() {
        val flattened = flatten(
            "Host",
            """
                package flattening::locals
                @VerificationCase
                class Host {
                    var counter: int := 0
                    redefine tran {
                        var delta: int := 2
                        assume(counter < 3)
                        counter := counter + delta
                    }
                    redefine prop {
                        return EF counter == 2
                    }
                }
            """,
        )

        val mainTransition = flattened.inlinedOxsts.mainTransition
        val local = mainTransition.eAllOfType<LocalVarDeclarationOperation>().single()
        assertThat(local.expression).isInstanceOfSatisfying(LiteralInteger::class.java) {
            assertThat(it.value).isEqualTo(2)
        }
        assertThat(mainTransition.eAllOfType<HavocOperation>().toList()).isEmpty()
    }

    @Test
    fun `each unrolled copy of an inline for body declares its own local`() {
        val flattened = flatten(
            "Host",
            """
                package flattening::locals
                class Worker {
                    var busy: bool := false
                }
                @VerificationCase
                class Host {
                    contains workers: Worker[0..*]
                    contains first: Worker subsets workers
                    contains second: Worker subsets workers
                    var total: int := 0
                    redefine tran {
                        inline for (index in 0..1) {
                            var step: int := index + 1
                            total := total + step
                        }
                        inline for (worker in workers) {
                            var current: Worker := worker
                            assume(!current.busy)
                        }
                    }
                    redefine prop {
                        return EF total == 3
                    }
                }
            """,
        )

        val names = flattened.inlinedOxsts.mainTransition.eAllOfType<LocalVarDeclarationOperation>().map {
            it.name
        }.toList()
        assertThat(names).hasSize(4).doesNotHaveDuplicates()
    }
}
