/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CastExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EF
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CastInliningTest : InliningTestBase() {
    @Test
    fun `cast around a temporal operator at the property level is removed during inlining`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_in_property
                @VerificationCase
                class Case {
                    var counter: int := 0
                    redefine tran {
                        counter := counter + 1
                    }
                    redefine prop {
                        return (EF counter == 5) as bool
                    }
                }
            """,
        ) {
            val inlined = inlineAll(it).inlinedOxsts
            val propertyExpression = inlined.property.expression
            assertThat(propertyExpression)
                .`as`("property expression should be a bare temporal operator, not a cast")
                .isInstanceOf(TemporalOperator::class.java)
            assertThat(inlined.property.eAllOfType<CastExpression>().toList())
                .`as`("every cast should have been removed by the inliner")
                .isEmpty()
            val temporalOperators = inlined.property.eAllOfType<TemporalOperator>().toList()
            assertThat(temporalOperators).hasSize(1)
            assertThat(temporalOperators.single()).isInstanceOf(EF::class.java)
        }
    }

    @Test
    fun `cast on a scalar that the backend can evaluate is removed`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_scalar
                @VerificationCase
                class Case {
                    var anything: any := 0
                    redefine tran {
                        var number: int := 0
                        number := anything as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            val inlined = inlineAll(it).inlinedOxsts
            assertThat(inlined.eAllOfType<CastExpression>().toList())
                .`as`("every cast should have been stripped")
                .isEmpty()
        }
    }

    @Test
    fun `a narrowing cast of an instance is erased in a transition and in a property`() {
        assertInlinedModel(
            "Case",
            testModel(javaClass, "narrowing_cast.semantifyr"),
            $$$$"""
                init {
                    root.reference := root.child
                }

                tran {
                    var 'narrowed$$$local0': inlining::tests::instance_cast::Child[0..1] := nothing
                    'narrowed$$$local0' := root.reference
                }

                prop {
                    AG root.reference == nothing || root.reference == root.child
                }
            """,
        )
    }

    @Test
    fun `widening cast is rejected at inline time`() {
        prepare(
            "Case",
            """
                package inlining::tests::widening_cast
                @VerificationCase
                class Case {
                    var counter: int := 0
                    redefine tran {
                        var anything: any := 0
                        anything := counter as any
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertThatThrownBy {
                inlineAll(it)
            }.hasMessageContaining("widen")
        }
    }

    @Test
    fun `incorrect narrowing cast is rejected at inline time`() {
        prepare(
            "Case",
            """
                package inlining::tests::widening_cast
                @VerificationCase
                class Case {
                    var counter: int := 0
                    redefine tran {
                        var measurement: real := 0.0
                        counter := measurement as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertThatThrownBy {
                inlineAll(it)
            }.hasMessageContaining("widen")
        }
    }

    @Test
    fun `a cast of a compile-time value of another type is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_a_constant
                @VerificationCase
                class Case {
                    var count: int := 0
                    tran take(static anything: any) {
                        count := anything as int
                    }
                    redefine tran {
                        inline take(true)
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an any parameter to a type unrelated to its run-time argument is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_a_run_time_argument
                @VerificationCase
                class Case {
                    var count: int := 0
                    var flag: bool := false
                    tran take(anything: any) {
                        flag := anything as bool
                    }
                    redefine tran {
                        inline take(count)
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of a data feature whose value is of another type is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_a_data_feature
                @VerificationCase
                class Case {
                    refers anything: any = true
                    var count: int := 0
                    redefine tran {
                        count := anything as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an instance feature to a class its instance is not is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_instance_feature
                class Base {
                }
                class Left : Base {
                }
                class Right : Base {
                }
                @VerificationCase
                class Case {
                    contains left: Left[1]
                    refers base: Base = left
                    redefine tran {
                        var narrowed: Right[0..1] := nothing
                        narrowed := base as Right
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of a feature that holds no instance to a class of exactly one is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_empty_feature
                class Base {
                }
                class Left : Base {
                }
                @VerificationCase
                class Case {
                    refers base: Base[0..1] = nothing
                    redefine tran {
                        var narrowed: Left[0..1] := nothing
                        narrowed := base as Left
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an array feature to another length is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_array_of_another_length
                @VerificationCase
                class Case {
                    refers values: int[2] = [1, 2]
                    redefine tran {
                        var narrowed: int := 0
                        narrowed := values as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an array feature to an element type one of its elements is not is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_array_with_another_element
                @VerificationCase
                class Case {
                    refers values: any[1] = [true]
                    redefine tran {
                        var narrowed: int := 0
                        narrowed := values as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an instance feature to the class of its instance is erased`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_a_fitting_instance_feature
                class Base {
                }
                class Left : Base {
                }
                @VerificationCase
                class Case {
                    contains left: Left[1]
                    refers base: Base = left
                    redefine tran {
                        var narrowed: Left[0..1] := nothing
                        narrowed := base as Left
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            val inlined = inlineAll(it).inlinedOxsts
            assertThat(inlined.eAllOfType<CastExpression>().toList()).isEmpty()
        }
    }

    @Test
    fun `a cast of an any variable reads the values of its own instance only`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_any_variable_per_instance
                class Holder {
                    var anything: any := 0
                }
                @VerificationCase
                class Case {
                    contains numbers: Holder[1]
                    contains flags: Holder[1]
                    var count: int := 0
                    redefine tran {
                        flags.anything := true
                        count := numbers.anything as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            val inlined = inlineAll(it).inlinedOxsts
            assertThat(inlined.eAllOfType<CastExpression>().toList()).isEmpty()
        }
    }

    @Test
    fun `a cast of a local any variable assigned a value of another type is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_assigned_local_any_variable
                @VerificationCase
                class Case {
                    var count: int := 0
                    redefine tran {
                        var anything: any := 0
                        anything := true
                        count := anything as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an any variable whose initial value is of another type is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_initialized_any_variable
                @VerificationCase
                class Case {
                    var anything: any := true
                    var count: int := 0
                    redefine tran {
                        count := anything as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an any variable assigned a value of another type is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_assigned_any_variable
                @VerificationCase
                class Case {
                    var anything: any := 0
                    var count: int := 0
                    redefine tran {
                        anything := true
                        count := anything as int
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of an any parameter bound to a value of another type is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_a_bound_any_parameter
                @VerificationCase
                class Case {
                    var flag: bool := false
                    var count: int := 0
                    tran take(anything: any) {
                        count := anything as int
                    }
                    redefine tran {
                        inline take(flag)
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    @Test
    fun `a cast of a call that expands to a value of another type is a source error`() {
        prepare(
            "Case",
            """
                package inlining::tests::cast_of_an_any_call
                @VerificationCase
                class Case {
                    var count: int := 0
                    var flag: bool := false
                    prop anything(): any {
                        return count
                    }
                    redefine tran {
                        flag := anything() as bool
                    }
                    redefine prop {
                        return EF true
                    }
                }
            """,
        ) {
            assertCastRefused(it)
        }
    }

    private fun assertCastRefused(prepared: Prepared) {
        val prefix = SourceLocation.prefixFor(prepared.inlinedOxsts.classDeclaration.eAllOfType<CastExpression>().single())
        assertThat(prefix).isNotEmpty()
        assertThatThrownBy {
            inlineAll(prepared)
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageStartingWith(prefix)
    }
}
