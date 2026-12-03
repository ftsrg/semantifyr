/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolationException
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Portfolios
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.io.path.Path
import kotlin.io.path.copyTo
import kotlin.io.path.createDirectories

class SysMLLibraryErrorTests {

    private val helper = SysMLv2FrontendTestHelper()
    private val artifactRoot = SysMLv2FrontendTestHelper.testArtifactRoot(SysMLLibraryErrorTests::class.java)

    // the SysML CLI reads every model next to the source, so the model gets a workspace of its own
    @Test
    suspend fun `a part exhibiting two states fails with the library's error on the SysML element of its declaration`() {
        val workspace = artifactRoot.resolve("workspace").createDirectories()
        SysMLv2FrontendTestHelper.SEMANTICS_ROOT.resolve("Verification.sysml").copyTo(workspace.resolve("Verification.sysml"), overwrite = true)
        val model = Path("src", "integrationTest", "resources", "SysMLLibraryErrorTests", "two_exhibited_states.sysml").copyTo(workspace.resolve("two_exhibited_states.sysml"), overwrite = true)
        val frontend = helper.buildFrontend(model, Portfolios.SmartFull, artifactRoot.resolve("output"))
        val case = frontend.verificationCases().single()

        val exception = assertThrows<PatternViolationException> {
            frontend.verify(case)
        }

        val violation = exception.violations.single()
        assertThat(violation.source.name).isEqualTo("severalExhibitedStates")
        assertThat(violation.match.toString()).isEqualTo("(root.system)")
        assertThat(violation.locationText).isEqualTo("two_exhibited_states.sysml: TwoExhibitedStatesCase::system")
    }

}
