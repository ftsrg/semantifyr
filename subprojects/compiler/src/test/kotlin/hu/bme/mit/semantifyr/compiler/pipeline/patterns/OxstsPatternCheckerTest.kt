/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

class OxstsPatternCheckerTest {

    private val instanceTree = mock<InstanceTree>()

    private val refineryModelProvider = mock<RefineryModelProvider>()

    private val patternViolationChecker = mock<PatternViolationChecker>()

    private val patternViolationReporter = mock<PatternViolationReporter>()

    private val oxstsPatternChecker = OxstsPatternChecker(refineryModelProvider, patternViolationChecker, patternViolationReporter)

    @Test
    fun `violations end the compilation with their diagnostics`() {
        val violation = PatternViolation.ErrorPredicate(OxstsFactory.eINSTANCE.createPatternDeclaration(), PatternMatch(emptyList()))
        val diagnostic = LocatedPatternViolation(violation, OxstsFactory.eINSTANCE.createClassDeclaration(), "")
        whenever(refineryModelProvider.getModelOrNull(instanceTree)).thenReturn(mock())
        whenever(patternViolationChecker.check(instanceTree)).thenReturn(listOf(violation))
        whenever(patternViolationReporter.diagnosticsOf(instanceTree, listOf(violation))).thenReturn(listOf(diagnostic))

        assertThatThrownBy {
            oxstsPatternChecker.check(InstantiatedCompilationContext(mock(), instanceTree))
        }.isInstanceOfSatisfying(LocatedDiagnosticException::class.java) {
            assertThat(it.diagnostics).containsExactly(diagnostic)
        }
    }

    @Test
    fun `patterns that hold let the compilation go on`() {
        whenever(refineryModelProvider.getModelOrNull(instanceTree)).thenReturn(mock())
        whenever(patternViolationChecker.check(instanceTree)).thenReturn(emptyList())

        assertThatCode {
            oxstsPatternChecker.check(InstantiatedCompilationContext(mock(), instanceTree))
        }.doesNotThrowAnyException()
    }

    @Test
    fun `a compilation without patterns checks nothing`() {
        whenever(refineryModelProvider.getModelOrNull(instanceTree)).thenReturn(null)

        oxstsPatternChecker.check(InstantiatedCompilationContext(mock(), instanceTree))

        verifyNoInteractions(patternViolationChecker, patternViolationReporter)
    }

}
