/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import hu.bme.mit.semantifyr.compiler.pipeline.flattening.FlatteningTestBase
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.catchThrowable
import org.junit.jupiter.api.Test

class PropertyObservationTest : FlatteningTestBase() {

    @Test
    fun `a run-time observed property is written last in every init and main branch and read nowhere`() {
        val compilation = flatten("Observed", MODEL)
        val model = compilation.inlinedOxsts

        val recorded = compilation.transitionCallTraces.propertyObservations.filterIsInstance<PropertyObservation.Recorded>().single()
        assertThat(recorded.propertyDeclaration.name).isEqualTo("lit")
        val lastSteps = (model.initTransition.branches + model.mainTransition.branches).map {
            it.steps.last() as AssignmentOperation
        }
        assertThat(lastSteps).isNotEmpty.allSatisfy {
            assertThat((it.reference as ElementReference).element).isSameAs(recorded.variable)
        }
        val references = model.eAllOfType<ElementReference>().filter {
            it.element === recorded.variable
        }.toList()
        assertThat(references).hasSameSizeAs(lastSteps).allSatisfy {
            assertThat((it.eContainer() as AssignmentOperation).reference).isSameAs(it)
        }
    }

    @Test
    fun `an observed property known at compile time is a constant and records no variable`() {
        val compilation = flatten("Observed", MODEL)

        val constant = compilation.transitionCallTraces.propertyObservations.filterIsInstance<PropertyObservation.Constant>().single()
        assertThat(constant.propertyDeclaration.name).isEqualTo("wattage")
        assertThat((constant.evaluation as IntegerEvaluation).value).isEqualTo(60)
        assertThat(compilation.transitionCallTraces.propertyVariables).hasSize(1)
    }

    @Test
    fun `an observed property read through a holder that may hold nothing is refused naming the property and the instance`() {
        val thrown = catchThrowable {
            flatten("ThroughAbsent", MODEL)
        }

        assertThat(thrown).hasMessageEndingWith("The observed property 'selectedLit' cannot be evaluated on root: it reads through a reference that may hold nothing.")
    }

    @Test
    fun `an observed property dividing by a value that may be zero is refused naming the property and the instance`() {
        val thrown = catchThrowable {
            flatten("Dividing", MODEL)
        }

        assertThat(thrown).hasMessageEndingWith("The observed property 'share' cannot be evaluated on root: it divides by a value that may be zero.")
    }

    companion object {
        private val MODEL = testModel(PropertyObservationTest::class.java, "model.semantifyr")
    }

}
