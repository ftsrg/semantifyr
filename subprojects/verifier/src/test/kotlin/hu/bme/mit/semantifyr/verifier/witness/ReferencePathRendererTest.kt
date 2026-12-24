/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier.witness

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

@InjectWithOxsts
class ReferencePathRendererTest {

    @Inject
    private lateinit var renderer: ReferencePathRenderer

    @Test
    fun `an expression that is not a reference path is refused`() {
        val sum = OxstsFactory.createArithmeticBinaryOperator().also {
            it.left = OxstsFactory.createLiteralInteger(1)
            it.right = OxstsFactory.createLiteralInteger(2)
        }

        assertThatThrownBy {
            renderer.render(sum)
        }.isInstanceOf(IllegalStateException::class.java)
    }

}
