/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.context.CreatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.OxstsInstantiator
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class RefineryModelProviderTest : PatternEvaluationTestBase() {

    @Test
    fun `a binding that reads a pattern while the model is filled is a located error at its feature`() {
        val model = """
            package patterns::reentrant

            class Message {
                refers priority: int = 1
            }

            class Station {
                contains messages: Message[0..*]

                derived refers urgent: Message[0..*] {
                    messages(self, urgent)
                    priority(urgent) > 0
                }

                refers watched: Message[0..*] = urgent
            }

            error pred watching(station: Station) {
                watched(station, _)
            }

            class Case {
                contains station: Station {
                    contains only: Message subsets messages
                }
            }
        """.trimIndent()
        val reentrant = parse(model, "reentrant.semantifyr")
        val watched = reentrant.classNamed("Station").featureNamed("watched")

        prepare(reentrant.classNamed("Case"), OptimizationConfig.NONE) {
            val refineryModelProvider = it.compilationInjector.getInstance(RefineryModelProvider::class.java)

            assertThatThrownBy {
                refineryModelProvider.getModel(it.context.instanceTree)
            }.isInstanceOf(IllegalStateException::class.java).hasMessageStartingWith(SourceLocation.prefixFor(watched))
        }
    }

    @Test
    fun `each tree has one model of its own`() {
        val model = """
            package patterns::trees

            class Queue

            error pred queued(queue: Queue) {
                Queue(queue)
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val trees = parse(model, "trees.semantifyr")

        prepare(trees.classNamed("Case"), OptimizationConfig.NONE) {
            val refineryModelProvider = it.compilationInjector.getInstance(RefineryModelProvider::class.java)
            val otherTree = it.compilationInjector.getInstance(OxstsInstantiator::class.java).instantiate(CreatedCompilationContext(it.inlinedOxsts)).instanceTree

            val first = refineryModelProvider.getModel(it.context.instanceTree)

            assertThat(refineryModelProvider.getModel(it.context.instanceTree)).isSameAs(first)
            assertThat(refineryModelProvider.getModel(otherTree)).isNotSameAs(first)
        }
    }

    @Test
    fun `a tree without an evaluable pattern has no model, and its patterns are collected once`() {
        val patternCollector = mock<PatternCollector>()
        val first = mock<InstanceTree>()
        val second = mock<InstanceTree>()
        whenever(patternCollector.evaluablePatterns(any())).thenReturn(emptySet())
        val refineryModelProvider = RefineryModelProvider(patternCollector, mock(), mock(), mock())

        val models = listOf(first, first, second, second).map {
            refineryModelProvider.getModelOrNull(it)
        }

        assertThat(models).containsOnlyNulls()
        verify(patternCollector, times(1)).evaluablePatterns(first)
        verify(patternCollector, times(1)).evaluablePatterns(second)
    }

}
