/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend

import com.google.inject.Inject
import hu.bme.mit.semantifyr.backend.witness.Fraction
import hu.bme.mit.semantifyr.backend.witness.WitnessState
import hu.bme.mit.semantifyr.backend.witness.WitnessStateValue
import hu.bme.mit.semantifyr.backend.witness.linearInlinedWitness
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.ecore.EObject
import org.junit.jupiter.api.Test

@InjectWithOxsts
class ModelEncodingTest {

    @Inject
    private lateinit var models: BackendTestModels

    private object RefusingReals : BackendCapabilityChecker() {
        override fun describeUnsupported(element: EObject): String? {
            if (element is VariableDeclaration && element.typeSpecification.domain.name == "real") {
                return "variables of type real"
            }
            return null
        }
    }

    private fun namesOf(inlinedOxsts: InlinedOxsts): List<String> {
        return inlinedOxsts.variables.map {
            it.name
        }
    }

    private fun lamp(property: String): InlinedOxsts {
        return models.parse(
            """
                inlined oxsts of semantifyr::Anything
                var level : int := 0
                var warmth : real := 0.0
                var lit : bool := false
                var warm : bool := false
                var heat : real := 0.0
                init {
                }
                tran {
                    level := level + 1
                    if (warmth < 1.0) {
                        warmth := 2.0
                    }
                    lit := level > 0
                    warm := warmth > 1.0
                    heat := warmth
                }
                prop {
                    $property
                }
            """,
        )
    }

    @Test
    fun `an observation the backend refuses is left out with the variables only it needs, and the compiled model stays whole`() {
        val compiled = lamp("AG level >= 0")
        val before = namesOf(compiled)

        val encoding = RefusingReals.encode(compiled, observing(compiled, "lit", "warm", "heat"))

        assertThat(encoding.unsupported).isEmpty()
        assertThat(namesOf(encoding.model.inlinedOxsts)).containsExactly("level", "lit")
        assertThat(encoding.model.inlinedOxsts.eAllOfType<IfOperation>().toList()).isEmpty()
        assertThat(encoding.model.traceMap.observedVariables).containsExactly(encoding.model.inlinedOxsts.variables.last())
        assertThat(encoding.model.absentVariables).containsExactlyInAnyOrder(compiled.variables[3], compiled.variables[4])
        assertThat(namesOf(compiled)).isEqualTo(before)
    }

    @Test
    fun `a refusal the property needs refuses the model, naming nothing kept for an observation`() {
        val compiled = lamp("AG warmth >= 0.0")

        val encoding = RefusingReals.encode(compiled, observing(compiled, "lit", "warm", "heat"))

        assertThat(encoding.unsupported).singleElement().satisfies({
            assertThat(it.element).isSameAs(compiled.variables[1])
        })
    }

    @Test
    fun `a model whose every observation is supported is encoded as compiled`() {
        val compiled = lamp("AG level >= 0")

        val encoding = UnlimitedCapabilityChecker.encode(compiled, observing(compiled, "lit", "warm", "heat"))

        assertThat(encoding.model.inlinedOxsts).isSameAs(compiled)
        assertThat(encoding.model.absentVariables).isEmpty()
    }

    @Test
    fun `a witness of the encoded model speaks of the compiled model's variables and names the absent ones`() {
        val compiled = lamp("AG level >= 0")
        val model = RefusingReals.encode(compiled, observing(compiled, "lit", "warm", "heat")).model
        val encodedLevel = model.inlinedOxsts.variables.first()
        val state = WitnessState(listOf(WitnessStateValue(encodedLevel, OxstsFactory.createLiteralInteger(1))), emptyList(), Fraction.ZERO)

        val witness = model.restore(linearInlinedWitness(model.inlinedOxsts, listOf(state)))

        assertThat(witness.inlinedOxsts).isSameAs(compiled)
        assertThat(witness.initializedState.values.single().variable).isSameAs(compiled.variables.first())
        assertThat(witness.absentVariables).containsExactlyInAnyOrder(compiled.variables[3], compiled.variables[4])
    }
}
