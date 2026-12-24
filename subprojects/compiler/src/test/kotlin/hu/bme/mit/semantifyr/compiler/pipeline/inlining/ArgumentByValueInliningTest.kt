/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import hu.bme.mit.semantifyr.compiler.pipeline.flattening.OxstsFlattener
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class ArgumentByValueInliningTest : InliningTestBase() {

    @Test
    fun `swap reads both arguments before the body writes either`() {
        assertInlinedModel(
            "Host",
            testModel(javaClass, "swap.semantifyr"),
            $$$$"""
                init {
                }

                tran {
                    var 'first$$$local0': int := root.x
                    var 'second$$$local1': int := root.y
                    root.x := 'second$$$local1'
                    root.y := 'first$$$local0'
                }

                prop {
                    EF root.x == 2 && root.y == 1
                }
            """,
        )
    }

    @Test
    fun `a parameter read after the body writes its argument reads the value at the call`() {
        assertInlinedModel(
            "Host",
            testModel(javaClass, "parameter_read_after_write.semantifyr"),
            $$$$"""
                init {
                }

                tran {
                    var 'old$$$local0': int := root.counter
                    root.counter := root.counter + 1
                    root.previous := 'old$$$local0'
                }

                prop {
                    AG root.previous < root.counter
                }
            """,
        )
    }

    @Test
    fun `a constant argument is substituted`() {
        assertInlinedModel(
            "Host",
            """
                package inlining::tests
                @VerificationCase
                class Host {
                    var counter: int := 0
                    tran add(amount: int) {
                        counter := counter + amount
                    }
                    redefine tran {
                        inline add(2)
                    }
                    redefine prop {
                        return EF counter == 2
                    }
                }
            """,
            """
                init {
                }

                tran {
                    root.counter := root.counter + 2
                }

                prop {
                    EF root.counter == 2
                }
            """,
        )
    }

    @Test
    fun `a run-time argument of a static parameter is a source error`() {
        prepare(
            "Host",
            """
                package inlining::tests
                @VerificationCase
                class Host {
                    var counter: int := 0
                    tran add(static amount: int) {
                        counter := counter + amount
                    }
                    redefine tran {
                        inline add(counter)
                    }
                }
            """,
        ) {
            assertThatThrownBy {
                inlineAll(it)
            }
                .isInstanceOf(IllegalStateException::class.java)
                .hasMessageContaining("The static parameter 'amount' takes a compile-time argument")
        }
    }

    @Test
    fun `a run-time instance passed to a traced any parameter is passed and recorded in its class, and flattens`() {
        prepare(
            "Host",
            """
                package inlining::tests
                class Lamp {
                }
                @VerificationCase
                class Host {
                    contains first: Lamp
                    contains second: Lamp
                    var current: Lamp := first
                    @Trace
                    tran note(value: any) {
                    }
                    redefine tran {
                        choice {
                            current := first
                        } or {
                            current := second
                        }
                        inline note(current)
                    }
                    redefine prop {
                        return AG true
                    }
                }
            """,
            OptimizationConfig.NONE,
        ) {
            val inlined = inlineAll(it)
            val temporary = inlined.inlinedOxsts.eAllOfType<LocalVarDeclarationOperation>().single()
            val recorded = inlined.transitionCallTraces.argumentVariables.single()

            assertThat(temporary.typeSpecification.domain.name).isEqualTo("Lamp")
            assertThat(recorded.typeSpecification.domain.name).isEqualTo("Lamp")

            val flattened = it.compilationInjector.getInstance(OxstsFlattener::class.java).flatten(inlined)
            val domain = flattened.flatteningInfo.variableInstanceDomains.getValue(recorded).map { instance ->
                instance.name.substringAfterLast("$")
            }
            assertThat(domain).containsExactlyInAnyOrder("first", "second")
        }
    }

}
