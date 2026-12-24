/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class RuntimeForInliningTest : InliningTestBase() {

    @Test
    fun `a non-inline for over an integer range stays a for in the inlined main transition`() {
        prepare(
            "Host",
            """
                package inlining::tests
                @VerificationCase
                class Host {
                    var total: int := 0
                    redefine tran {
                        for (index in 1..3) {
                            total := total + index
                        }
                    }
                    redefine prop {
                        return EF total == 6
                    }
                }
            """,
        ) {
            val inlined = inlineAll(it).inlinedOxsts

            assertThat(inlined.mainTransition.eAllOfType<ForOperation>().toList()).hasSize(1)
        }
    }

    @Test
    fun `a for over a feature bound to an unbounded range is rejected at the for`() {
        prepare(
            "Host",
            """
                package inlining::tests
                @VerificationCase
                class Host {
                    refers unbounded: int[0..*] = 0..*
                    var total: int := 0
                    redefine tran {
                        for (index in unbounded) {
                            total := total + index
                        }
                    }
                    redefine prop {
                        return EF total == 6
                    }
                }
            """,
        ) {
            val prefix = SourceLocation.prefixFor(it.inlinedOxsts.classDeclaration.eAllOfType<ForOperation>().single())

            assertThat(prefix).isNotEmpty()
            assertThatThrownBy {
                inlineAll(it)
            }.isInstanceOf(IllegalStateException::class.java)
                .hasMessageStartingWith(prefix)
                .hasMessageContaining("bounded range")
        }
    }
}
