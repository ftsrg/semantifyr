/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.inlining

import org.junit.jupiter.api.Test

class PatternCallInliningTest : InliningTestBase() {

    @Test
    fun `a compile-time pattern call in a transition is replaced by its value`() {
        assertInlinedModel(
            "Host",
            """
                package inlining::tests::pattern_call

                class Message {
                    refers priority: int = 0
                }

                pred pressing(message: Message) {
                    priority(message) > 1
                }

                @VerificationCase
                class Host {
                    contains calm: Message
                    contains urgent: Message {
                        redefine refers priority: int = 2
                    }
                    var calmPressing: bool := true
                    var urgentPressing: bool := false

                    redefine tran {
                        calmPressing := pressing(calm)
                        urgentPressing := pressing(urgent)
                    }

                    redefine prop {
                        return EF urgentPressing
                    }
                }
            """,
            """
                init {
                }

                tran {
                    root.calmPressing := false
                    root.urgentPressing := true
                }

                prop {
                    EF root.urgentPressing
                }
            """,
        )
    }

    @Test
    fun `a pattern call takes the argument of a static transition parameter from the inlined call`() {
        assertInlinedModel(
            "Host",
            """
                package inlining::tests::static_argument

                class Message {
                    refers priority: int = 0
                }

                pred pressing(message: Message) {
                    priority(message) > 1
                }

                @VerificationCase
                class Host {
                    contains calm: Message
                    contains urgent: Message {
                        redefine refers priority: int = 2
                    }
                    var pressed: int := 0

                    tran count(static message: Message) {
                        inline if (pressing(message)) {
                            pressed := pressed + 1
                        }
                    }

                    redefine tran {
                        inline count(calm)
                        inline count(urgent)
                    }

                    redefine prop {
                        return EF pressed == 1
                    }
                }
            """,
            """
                init {
                }

                tran {
                    root.pressed := root.pressed + 1
                }

                prop {
                    EF root.pressed == 1
                }
            """,
        )
    }

}
