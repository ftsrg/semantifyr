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
    fun `errors end the compilation with their diagnostics alone`() {
        val error = located(PatternViolation.ErrorPredicate(OxstsFactory.eINSTANCE.createPatternDeclaration(), PatternMatch(emptyList())))
        val warning = located(PatternViolation.WarningPredicate(OxstsFactory.eINSTANCE.createPatternDeclaration(), PatternMatch(emptyList())))
        givenViolations(warning, error)

        assertThatThrownBy {
            oxstsPatternChecker.check(InstantiatedCompilationContext(mock(), instanceTree))
        }.isInstanceOfSatisfying(LocatedDiagnosticException::class.java) {
            assertThat(it.diagnostics).containsExactly(error)
        }
    }

    @Test
    fun `warnings are returned and let the compilation go on`() {
        val warning = located(PatternViolation.WarningPredicate(OxstsFactory.eINSTANCE.createPatternDeclaration(), PatternMatch(emptyList())))
        givenViolations(warning)

        assertThat(oxstsPatternChecker.check(InstantiatedCompilationContext(mock(), instanceTree))).containsExactly(warning)
    }

    @Test
    fun `patterns that hold let the compilation go on`() {
        givenViolations()

        assertThat(oxstsPatternChecker.check(InstantiatedCompilationContext(mock(), instanceTree))).isEmpty()
    }

    @Test
    fun `a compilation without patterns checks nothing`() {
        whenever(refineryModelProvider.getModelOrNull(instanceTree)).thenReturn(null)

        oxstsPatternChecker.check(InstantiatedCompilationContext(mock(), instanceTree))

        verifyNoInteractions(patternViolationChecker, patternViolationReporter)
    }

    private fun located(violation: PatternViolation): LocatedPatternViolation {
        return LocatedPatternViolation(violation, OxstsFactory.eINSTANCE.createClassDeclaration(), "")
    }

    private fun givenViolations(vararg diagnostics: LocatedPatternViolation) {
        val violations = diagnostics.map {
            it.violation
        }
        whenever(refineryModelProvider.getModelOrNull(instanceTree)).thenReturn(mock())
        whenever(patternViolationChecker.check(instanceTree)).thenReturn(violations)
        whenever(patternViolationReporter.diagnosticsOf(instanceTree, violations)).thenReturn(diagnostics.toList())
    }

}
