/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class PatternEvaluatorProviderTest {

    private val tree = mock<InstanceTree>()

    private val root = Instance(mock(), parent = null, tree = tree)

    private val first = Instance(mock(), parent = root, tree = tree)

    private val second = Instance(mock(), parent = root, tree = tree)

    private val patternEvaluatorFactory = mock<PatternEvaluator.Factory>()

    private val patternEvaluatorProvider = PatternEvaluatorProvider(patternEvaluatorFactory)

    init {
        whenever(tree.rootInstance).thenReturn(root)
        whenever(patternEvaluatorFactory.create(any())).thenAnswer {
            mock<PatternEvaluator>()
        }
    }

    @Test
    fun `a class member is evaluated at each instance by one evaluator of its own`() {
        val member = OxstsFactory.eINSTANCE.createPatternDeclaration()
        OxstsFactory.eINSTANCE.createClassDeclaration().members += member

        val evaluators = listOf(first, first, second).map {
            patternEvaluatorProvider.getEvaluator(it, member)
        }

        assertThat(evaluators[1]).isSameAs(evaluators[0])
        assertThat(evaluators[2]).isNotSameAs(evaluators[0])
        verify(patternEvaluatorFactory, times(1)).create(first)
        verify(patternEvaluatorFactory, times(1)).create(second)
    }

    @Test
    fun `a package member is evaluated at the root by one evaluator from every instance`() {
        val global = OxstsFactory.eINSTANCE.createPatternDeclaration()

        val evaluators = listOf(first, second).map {
            patternEvaluatorProvider.getEvaluator(it, global)
        }

        assertThat(evaluators[1]).isSameAs(evaluators[0])
        verify(patternEvaluatorFactory, times(1)).create(root)
    }

}
