/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PatternViolationCheckerTest : PatternEvaluationTestBase() {

    @Test
    fun `every match of an error predicate outside classes is a violation`() {
        val model = """
            package patterns::weights

            class Item {
                refers weight: int = 2
            }

            error pred heavy(item: Item) {
                weight(item, weight)
                weight > 1
            }

            class Case {
                contains light: Item {
                    redefine refers weight: int = 1
                }
                contains first: Item
                contains second: Item
            }
        """.trimIndent()
        val weights = parse(model, "weights.semantifyr")

        assertThat(violationsOf(weights.classNamed("Case"))).containsExactlyInAnyOrder(
            listOf("heavy", "root.first"),
            listOf("heavy", "root.second"),
        )
    }

    @Test
    fun `a class's error predicate is checked on each instance of the class`() {
        val model = """
            package patterns::invariant

            class Queue {
                refers capacity: int = 1

                error pred closed() {
                    capacity(self) == 0
                }
            }

            class ClosedQueue : Queue {
                redefine refers capacity: int = 0
            }

            class Case {
                contains open: Queue
                contains closed: ClosedQueue
            }
        """.trimIndent()
        val invariant = parse(model, "invariant.semantifyr")

        assertThat(violationsOf(invariant.classNamed("Case"))).containsExactly(listOf("closed", "root.closed"))
    }

    @Test
    fun `a match of a warning predicate, outside or in a class, is a warning`() {
        val model = """
            package patterns::warnings

            class Queue {
                refers capacity: int = 1

                warning pred closed() {
                    capacity(self) == 0
                }
            }

            warning pred wide(queue: Queue) {
                capacity(queue) > 1
            }

            error pred negative(queue: Queue) {
                capacity(queue) < 0
            }

            class Case {
                contains closed: Queue {
                    redefine refers capacity: int = 0
                }
                contains wide: Queue {
                    redefine refers capacity: int = 2
                }
                contains negative: Queue {
                    redefine refers capacity: int = -1
                }
                contains plain: Queue
            }
        """.trimIndent()
        val warnings = parse(model, "warnings.semantifyr")

        assertThat(violationsOf(warnings.classNamed("Case"))).containsExactlyInAnyOrder(
            listOf("warning", "closed", "root.closed"),
            listOf("warning", "wide", "root.wide"),
            listOf("negative", "root.negative"),
        )
    }

    @Test
    fun `a derived feature holding more or fewer instances than its multiplicity is a violation of its holder`() {
        val model = """
            package patterns::multiplicity

            class Message

            class Station {
                contains messages: Message[0..*]

                derived refers active: Message[1..2] {
                    messages(self, active)
                }
            }

            class Case {
                contains quiet: Station
                contains calm: Station {
                    contains only: Message subsets messages
                }
                contains crowded: Station {
                    contains first: Message subsets messages
                    contains second: Message subsets messages
                    contains third: Message subsets messages
                }
            }
        """.trimIndent()
        val multiplicity = parse(model, "multiplicity.semantifyr")

        assertThat(violationsOf(multiplicity.classNamed("Case"))).containsExactlyInAnyOrder(
            listOf("active", "root.quiet", 0),
            listOf("active", "root.crowded", 3),
        )
    }

    private fun violationsOf(caseClass: ClassDeclaration): List<List<Any>> {
        return prepare(caseClass, OptimizationConfig.NONE) { prepared ->
            prepared.compilationInjector.getInstance(PatternViolationChecker::class.java).check(prepared.context.instanceTree).map {
                when (it) {
                    is PatternViolation.ErrorPredicate -> listOf(it.definition.name) + argumentsOf(it.match)
                    is PatternViolation.WarningPredicate -> listOf("warning", it.definition.name) + argumentsOf(it.match)
                    is PatternViolation.Multiplicity -> listOf(it.definition.name, pathOf(it.holder), it.count)
                }
            }
        }
    }

}
