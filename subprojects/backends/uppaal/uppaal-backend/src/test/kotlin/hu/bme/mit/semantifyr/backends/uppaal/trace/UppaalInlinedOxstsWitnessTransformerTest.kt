/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.trace

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.BackendTestModels
import hu.bme.mit.semantifyr.backend.scopes.withVerificationScopeBlocking
import hu.bme.mit.semantifyr.backend.witness.InlinedWitness
import hu.bme.mit.semantifyr.backend.witness.WitnessFailedException
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalVariableTransformer
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalBackendModule
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

@InjectWithOxsts
class UppaalInlinedOxstsWitnessTransformerTest {

    @Inject
    private lateinit var models: BackendTestModels

    @Inject
    private lateinit var oxstsInjector: Injector

    private val inlinedOxsts: InlinedOxsts by lazy {
        models.parse(BackendTestModels.SATURATING_COUNTER_EXCEEDS_BOUND)
    }

    private fun transform(values: (String) -> Map<String, String>): InlinedWitness {
        return withVerificationScopeBlocking {
            val injector = oxstsInjector.createChildInjector(UppaalBackendModule())
            val counter = injector.getInstance(UppaalVariableTransformer::class.java).nameOf(inlinedOxsts.variables.single())
            val trace = UppaalTrace(
                listOf(
                    UppaalTraceState(
                        listOf(
                            "Model.Running",
                        ),
                        values(counter),
                    ),
                ),
            )
            injector.getInstance(UppaalInlinedOxstsWitnessTransformer::class.java).transform(inlinedOxsts, trace, emptyMap())
        }
    }

    @Test
    fun `a value that is no value of its type fails the read-back`() {
        val failure = assertThrows<WitnessFailedException> {
            transform {
                mapOf(
                    it to "1.5",
                )
            }
        }

        assertThat(failure.message).contains("holds 1.5 for")
    }

    @Test
    fun `a name of no variable fails the read-back`() {
        val failure = assertThrows<WitnessFailedException> {
            transform {
                mapOf(
                    "ghost" to "0",
                )
            }
        }

        assertThat(failure.message).contains("ghost, which names no variable of the model")
    }

    @Test
    fun `a for's loop variable and bound in a state are read past`() {
        val looping = models.parse(
            """
                inlined oxsts of semantifyr::Anything
                var counter : int := 0
                init {
                }
                tran {
                    for (index in 0..2) {
                        counter := index
                    }
                }
                prop {
                    AG true
                }
            """,
        )
        val counter = looping.variables.single()

        val witness = withVerificationScopeBlocking {
            val injector = oxstsInjector.createChildInjector(UppaalBackendModule())
            val names = injector.getInstance(UppaalVariableTransformer::class.java)
            val loopVariable = looping.eAllOfType<ForOperation>().single().loopVariable
            val trace = UppaalTrace(
                listOf(
                    UppaalTraceState(
                        listOf(
                            "Model.Running",
                        ),
                        mapOf(
                            names.nameOf(counter) to "2",
                            names.nameOf(loopVariable) to "2",
                            names.boundNameOf(loopVariable) to "2",
                        ),
                    ),
                ),
            )
            injector.getInstance(UppaalInlinedOxstsWitnessTransformer::class.java).transform(looping, trace, emptyMap())
        }

        val variables = witness.initializedState.values.map {
            it.variable
        }
        assertThat(variables).containsExactly(counter)
    }
}
