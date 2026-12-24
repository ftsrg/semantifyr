/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Portfolios
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.io.path.Path

class SysMLLibraryErrorTest {

    private val helper = SysMLv2FrontendTestHelper()
    private val artifactRoot = SysMLv2FrontendTestHelper.testArtifactRoot(SysMLLibraryErrorTest::class.java)

    @Test
    suspend fun `a part exhibiting two states fails with the library's error on the SysML element of its declaration`() {
        val frontend = helper.buildFrontend(MODEL, Portfolios.SmartFull, artifactRoot.resolve("output"))
        val case = frontend.verificationCases().single()

        val exception = assertThrows<LocatedDiagnosticException> {
            frontend.verify(case)
        }

        assertThat(exception.message).startsWith("two_exhibited_states.sysml: TwoExhibitedStatesCase::system: ")
    }

    companion object {
        private val MODEL = Path("src", "integrationTest", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryErrorTest", "two_exhibited_states.sysml")
    }
}
