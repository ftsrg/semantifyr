/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.theta.transformation.xsts

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendCapabilityChecker
import hu.bme.mit.semantifyr.backend.scopes.withVerificationScopeBlocking
import hu.bme.mit.semantifyr.backend.testModel
import hu.bme.mit.semantifyr.backends.theta.ThetaBackend
import hu.bme.mit.semantifyr.backends.theta.ThetaConfig
import hu.bme.mit.semantifyr.compiler.pipeline.context.TransitionCallTraceMap
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ThetaCapabilityCheckerTest : ThetaTransformationTestBase() {

    @Inject
    private lateinit var oxstsInjector: Injector

    private val colors = """
        package test::colors
        enum Color {
            Red,
            Green,
        }
    """

    private val notes = """
        package test::notes
        annotation Note(text: string)
    """

    private fun unsupported(body: String, type: Class<out ThetaCapabilityChecker> = ThetaCapabilityChecker::class.java): List<String> {
        return unsupportedIn("inlined oxsts of semantifyr::Anything\n${body.trimIndent()}", type)
    }

    private fun unsupportedIn(model: String, type: Class<out ThetaCapabilityChecker> = ThetaCapabilityChecker::class.java): List<String> {
        val inlinedOxsts = parse(model, colors, notes)
        return capabilityChecker(type).check(inlinedOxsts, TransitionCallTraceMap(emptyMap())).map {
            it.description
        }
    }

    @Test
    fun `a model of supported constructs passes`() {
        val unsupported = unsupportedIn(testModel("supported_constructs.semantifyr"))

        assertThat(unsupported).isEmpty()
    }

    @Test
    fun `every unsupported construct is reported`() {
        val unsupported = unsupported(
            """
                var ratio : real := 0.5
                var anything : any := 0
                var text : string := "text"
                var counter : int := 0
                init {
                }
                tran {
                    for (index in 0..2) {
                        counter := counter + index
                    }
                }
                prop {
                    AG true
                }
            """,
        )

        assertThat(unsupported).containsExactlyInAnyOrder(
            "variables of type real",
            "variables of type any",
            "real literals",
            "variables of type string",
            "string literals",
        )
    }

    @Test
    fun `a string argument of an annotation on a variable passes while a string variable does not`() {
        val unsupported = unsupported(
            """
                @test::notes::Note("a counter")
                var counter : int := 0
                var text : string := "text"
                init {
                }
                tran {
                    counter := counter + 1
                }
                prop {
                    AG counter >= 0
                }
            """,
        )

        assertThat(unsupported).containsExactlyInAnyOrder(
            "variables of type string",
            "string literals",
        )
    }

    private fun unsupportedWithClockBound(bound: Int): List<String> {
        return unsupported(
            """
                var elapsed : clock := 0
                var late : bool := false
                init {
                }
                tran {
                    choice {
                        assume(elapsed >= $bound)
                        late := true
                        elapsed := 0
                    } or {
                    }
                }
                prop {
                    AG !late
                }
            """,
        )
    }

    @Test
    fun `a clock bound one below the largest 32-bit integer is accepted`() {
        assertThat(unsupportedWithClockBound(2147483646)).isEmpty()
    }

    @Test
    fun `a clock bound at the largest 32-bit integer is reported, since its saturation is one above it`() {
        assertThat(unsupportedWithClockBound(2147483647)).containsExactly("clocks bounded at the largest 32-bit integer")
    }

    @Test
    fun `Horn solving refuses a clock test that is not closed, which the other configurations accept`() {
        val strictTest = """
            var elapsed : clock := 0
            var late : bool := false
            init {
            }
            tran {
                choice {
                    assume(elapsed > 2)
                    late := true
                    elapsed := 0
                } or {
                }
            }
            prop {
                AG !late
            }
        """

        assertThat(unsupported(strictTest, ThetaHornCapabilityChecker::class.java)).containsExactly("clock tests that are not closed")
        assertThat(unsupported(strictTest)).isEmpty()
    }

    @Test
    fun `the over-approximating configuration gets the Horn checker, CEGAR the plain one, and the others the loop-free one`() {
        assertThat(checkerOf(ThetaConfig.Chc)).isInstanceOf(ThetaHornCapabilityChecker::class.java)
        assertThat(checkerOf(ThetaConfig.CegarExpl)).isExactlyInstanceOf(ThetaCapabilityChecker::class.java)
        assertThat(checkerOf(ThetaConfig.BoundedBmc)).isExactlyInstanceOf(ThetaMonolithicCapabilityChecker::class.java)
    }

    @Test
    fun `CEGAR refuses a loop whose bounds read a variable, and the other configurations refuse every loop`() {
        val loops = parse(
            """
                inlined oxsts of semantifyr::Anything
                var last : int := 3
                var seen : int := 0
                init {
                }
                tran {
                    for (outer in 0..2) {
                        for (inner in 0..outer) {
                            seen := inner
                        }
                    }
                    for (index in 1..last) {
                        seen := index
                    }
                }
                prop {
                    AG seen >= 0
                }
            """.trimIndent(),
        )

        val refusals = ThetaConfig.entries.associateWith { config ->
            checkerOf(config).check(loops, TransitionCallTraceMap(emptyMap())).map {
                "${(it.element as ForOperation).loopVariable.name}: ${it.description}"
            }
        }

        val cegar = setOf(
            ThetaConfig.CegarExpl,
            ThetaConfig.CegarExplPredCombined,
            ThetaConfig.CegarPredCart,
        )
        for (config in ThetaConfig.entries) {
            if (config in cegar) {
                assertThat(refusals.getValue(config)).describedAs(config.id).containsExactly(
                    "index: for-operations whose bounds read a variable other than an enclosing loop's",
                )
            } else {
                assertThat(refusals.getValue(config)).describedAs(config.id).containsExactlyInAnyOrder(
                    "outer: for-operations",
                    "inner: for-operations",
                    "index: for-operations",
                )
            }
        }
    }

    private fun checkerOf(config: ThetaConfig): BackendCapabilityChecker {
        return withVerificationScopeBlocking {
            ThetaBackend().capabilityChecker(oxstsInjector, config)
        }
    }
}
