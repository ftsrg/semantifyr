/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.EcoreUtil2
import org.junit.jupiter.api.Test

class IfThenElseArgumentInliningTest : InliningTestBase() {

    @Test
    fun `an if-then-else argument substituted under an operator survives serialization`() {
        prepare(
            "Host",
            """
                package inlining::tests
                @VerificationCase
                class Host {
                    var flag: bool := true
                    prop matches(value: int): bool {
                        return value == 3
                    }
                    redefine prop {
                        return EF matches(if flag then 1 else 2)
                    }
                }
            """,
        ) {
            val inlined = inlineAll(it).inlinedOxsts

            val reparsed = parseHelper.parse(serializer.serialize(inlined))

            val comparison = EcoreUtil2.eAllOfType(reparsed.property, ComparisonOperator::class.java).single()
            assertThat(comparison.left).isInstanceOf(IfThenElse::class.java)
            assertThat(comparison.right).isNotInstanceOf(IfThenElse::class.java)
        }
    }
}
