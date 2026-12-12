/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.expression.CompileTimeExpressionEvaluatorProvider
import hu.bme.mit.semantifyr.compiler.pipeline.expression.InstanceEvaluation
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.math.BigInteger

class PatternEvaluatorTest : PatternEvaluationTestBase() {

    @Test
    fun `a derived feature holds at each holder that holder's matches, in tree order`() {
        val model = """
            package patterns::order

            class Message {
                refers priority: int = 1
            }

            class Station {
                contains messages: Message[0..*]
                refers chosen: Message[0..*]

                derived refers active: Message[0..*] {
                    chosen(self, active)
                    priority(active) > 0
                }
            }

            class Case {
                contains busy: Station {
                    contains first: Message subsets messages
                    contains second: Message subsets messages {
                        redefine refers priority: int = 0
                    }
                    contains third: Message subsets messages
                    refers last: Message subsets chosen = third
                    refers skipped: Message subsets chosen = second
                    refers earliest: Message subsets chosen = first
                }
                contains calm: Station {
                    contains only: Message subsets messages
                    refers picked: Message subsets chosen = only
                }
            }
        """.trimIndent()
        val order = parse(model, "order.semantifyr")
        val active = order.classNamed("Station").featureNamed("active")

        val values = prepare(order.classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            val compileTimeExpressionEvaluatorProvider = prepared.compilationInjector.getInstance(CompileTimeExpressionEvaluatorProvider::class.java)
            listOf("root.busy", "root.calm").map { path ->
                val evaluation = compileTimeExpressionEvaluatorProvider.getEvaluator(instanceAt(prepared, path)).evaluateElement(active) as InstanceEvaluation
                evaluation.instances.map {
                    pathOf(it)
                }
            }
        }

        assertThat(values).containsExactly(
            listOf("root.busy.first", "root.busy.third"),
            listOf("root.calm.only"),
        )
    }

    @Test
    fun `a class-member pattern matches at its own instance only`() {
        val model = """
            package patterns::member

            class Message

            class Queue {
                refers capacity: int = 1
                contains messages: Message[0..*]

                error pred full() {
                    count { messages(self, _) } >= capacity(self)
                }
            }

            class Case {
                contains loaded: Queue {
                    contains only: Message subsets messages
                }
                contains empty: Queue
            }
        """.trimIndent()
        val member = parse(model, "member.semantifyr")
        val full = member.classNamed("Queue").patternNamed("full")

        val matches = prepare(member.classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            listOf("root.loaded", "root.empty").map { path ->
                evaluatorOf(prepared, full, instanceAt(prepared, path)).matchesOf(full).map {
                    argumentsOf(it)
                }
            }
        }

        assertThat(matches).containsExactly(
            listOf(listOf("root.loaded")),
            emptyList(),
        )
    }

    @Test
    fun `a second request sees only its own input`() {
        val model = """
            package patterns::requests

            class Queue {
                refers capacity: int = 2
            }

            pred above(queue: Queue, limit: int) {
                capacity(queue) > limit
            }

            class Case {
                contains small: Queue
                contains large: Queue {
                    redefine refers capacity: int = 5
                }
                var seen: bool := false

                redefine tran {
                    inline if (above(small, 1)) {
                        seen := true
                    }
                }
            }
        """.trimIndent()
        val requests = parse(model, "requests.semantifyr")
        val above = requests.patternNamed("above")

        val matches = prepare(requests.classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            listOf(1L, 3L).map { limit ->
                evaluatorOf(prepared, above).matchesOf(above, mapOf(above.parameters[1] to BigInteger.valueOf(limit))).map {
                    argumentsOf(it)
                }
            }
        }

        assertThat(matches).containsExactly(
            listOf(
                listOf("root.small", BigInteger.ONE),
                listOf("root.large", BigInteger.ONE),
            ),
            listOf(
                listOf("root.large", BigInteger.valueOf(3)),
            ),
        )
    }

    @Test
    fun `a second request sees only its own rows of data`() {
        val model = """
            package patterns::rows

            class Queue {
                refers capacity: int = 2
            }

            pred roomAbove(queue: Queue, limit: int, room: int) {
                capacity(queue, room)
                room > limit
            }

            class Case {
                contains small: Queue
                contains large: Queue {
                    redefine refers capacity: int = 5
                }
                var seen: bool := false

                redefine tran {
                    inline if (roomAbove(small, 1, 2)) {
                        seen := true
                    }
                }
            }
        """.trimIndent()
        val rows = parse(model, "rows.semantifyr")
        val roomAbove = rows.patternNamed("roomAbove")

        val matches = prepare(rows.classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            listOf(1L, 3L).map { limit ->
                evaluatorOf(prepared, roomAbove).matchesOf(roomAbove, mapOf(roomAbove.parameters[1] to BigInteger.valueOf(limit))).map {
                    argumentsOf(it)
                }
            }
        }

        assertThat(matches).containsExactly(
            listOf(
                listOf("root.small", BigInteger.ONE, BigInteger.TWO),
                listOf("root.large", BigInteger.ONE, BigInteger.valueOf(5)),
            ),
            listOf(
                listOf("root.large", BigInteger.valueOf(3), BigInteger.valueOf(5)),
            ),
        )
    }

    @Test
    fun `an interrupted thread stops the evaluation of a pattern`() {
        val model = """
            package patterns::interrupted

            class Queue

            error pred queued(queue: Queue) {
                Queue(queue)
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val interrupted = parse(model, "interrupted.semantifyr")
        val queued = interrupted.patternNamed("queued")

        prepare(interrupted.classNamed("Case"), OptimizationConfig.NONE) {
            Thread.currentThread().interrupt()
            try {
                assertThatThrownBy {
                    evaluatorOf(it, queued).matchesOf(queued)
                }.isInstanceOf(InterruptedException::class.java)
            } finally {
                Thread.interrupted()
            }
        }
    }

    @Test
    fun `a pattern call holds exactly when its arguments match`() {
        val calls = parse(testModel(javaClass, "calls.semantifyr"), "calls.semantifyr")

        assertThat(guardsOf(calls.classNamed("Case"))).containsExactly(true, false, true, true, false, true, false, true, false)
    }

    @Test
    fun `an integer argument of a real input is promoted and named arguments are matched by name`() {
        val model = """
            package patterns::promoted

            class Queue {
                refers ratio: real = 1.5
            }

            pred above(queue: Queue, limit: real) {
                ratio(queue) > limit
            }

            class Case {
                contains queue: Queue
                var seen: bool := false

                redefine tran {
                    inline if (above(queue, 1)) {
                        seen := true
                    }
                    inline if (above(queue, 2)) {
                        seen := true
                    }
                    inline if (above(limit = 1, queue = queue)) {
                        seen := true
                    }
                }
            }
        """.trimIndent()
        val promoted = parse(model, "promoted.semantifyr")

        assertThat(guardsOf(promoted.classNamed("Case"))).containsExactly(true, false, true)
    }

    @Test
    fun `a pattern call whose argument is nothing or several instances is a located error`() {
        val model = """
            package patterns::arguments

            class Queue

            pred queued(queue: Queue) {
                Queue(queue)
            }

            class Case {
                contains queues: Queue[0..*]
                contains first: Queue subsets queues
                contains second: Queue subsets queues
                refers missing: Queue[0..1] = nothing
                var seen: bool := false

                redefine tran {
                    inline if (queued(missing)) {
                        seen := true
                    }
                    inline if (queued(queues)) {
                        seen := true
                    }
                }
            }
        """.trimIndent()
        val arguments = parse(model, "arguments.semantifyr")
        val case = arguments.classNamed("Case")
        val guards = guardExpressionsOf(case)

        prepare(case, OptimizationConfig.NONE) {
            val compileTimeExpressionEvaluatorProvider = it.compilationInjector.getInstance(CompileTimeExpressionEvaluatorProvider::class.java)
            for (guard in guards) {
                assertThatThrownBy {
                    compileTimeExpressionEvaluatorProvider.evaluate(instanceAt(it, "root"), guard)
                }.isInstanceOf(IllegalStateException::class.java).hasMessageStartingWith(SourceLocation.prefixFor(guard))
            }
        }
    }

    private fun guardsOf(case: ClassDeclaration): List<Boolean> {
        val guards = guardExpressionsOf(case)
        return prepare(case, OptimizationConfig.NONE) { prepared ->
            val compileTimeExpressionEvaluatorProvider = prepared.compilationInjector.getInstance(CompileTimeExpressionEvaluatorProvider::class.java)
            guards.map {
                (compileTimeExpressionEvaluatorProvider.evaluate(instanceAt(prepared, "root"), it) as BooleanEvaluation).value
            }
        }
    }

    private fun guardExpressionsOf(case: ClassDeclaration): List<Expression> {
        return case.eAllOfType<InlineIfOperation>().map {
            it.guard
        }.toList()
    }

}
