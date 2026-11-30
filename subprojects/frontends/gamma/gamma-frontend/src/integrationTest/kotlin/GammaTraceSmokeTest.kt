/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralInteger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RaiseEventAct
import hu.bme.mit.semantifyr.frontends.gamma.testing.GammaCorpus
import hu.bme.mit.semantifyr.frontends.gamma.testing.GammaFrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Portfolios
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class GammaTraceSmokeTest {

    companion object {
        private val helper = GammaFrontendTestHelper()
        private val artifactRoot = GammaFrontendTestHelper.testArtifactRoot(GammaTraceSmokeTest::class.java)
        private val PARAMETER_TRACE = Path("src", "integrationTest", "resources", "GammaTraceSmokeTest")
    }

    @Test
    suspend fun `the smoke model's EF case is verified and its witness and Gamma trace written`() {
        val entry = GammaCorpus.load(GammaCorpus.smoke).single {
            it.case.name == "OnReachable"
        }
        val gammaVerificationCase = helper.discoverInWorkspace(entry.directory, entry.model.file).single {
            it.declaration.name == entry.case.name
        }
        val frontend = helper.buildFrontend(
            portfolio = Portfolios.SmartFull,
            outputDirectory = artifactRoot,
        )

        val result = helper.checkVerificationCase(frontend, gammaVerificationCase, entry.case.expectedVerdict)
        val witness = result.witness

        assertThat(witness).describedAs("An EF case that passes has a witness").isNotNull()
        assertThat(witness!!.gammaTracePath).exists()
        val reportTrace = requireNotNull(result.outcome.report.trace)
        assertThat(witness.gammaTrace.steps).hasSize(1 + reportTrace.steps.size)
    }

    @Test
    suspend fun `a raised event's parameter value is an argument of its raise and of the output raise asserted in the Gamma trace`() {
        val gammaVerificationCase = helper.discoverInWorkspace(PARAMETER_TRACE, "ParameterTrace.gamma").single()
        val frontend = helper.buildFrontend(Portfolios.SmartFull, artifactRoot)

        val result = helper.checkVerificationCase(frontend, gammaVerificationCase, VerificationVerdict.Passed)

        val steps = result.witness!!.gammaTrace.steps
        val raised = steps.flatMap {
            it.acts
        }.filterIsInstance<RaiseEventAct>().single()
        val asserted = steps.flatMap {
            it.asserts
        }.filterIsInstance<RaiseEventAct>().single()
        assertThat(raised.arguments.map { (it as LiteralInteger).value }).containsExactly(7)
        assertThat(asserted.arguments.map { (it as LiteralInteger).value }).containsExactly(7)
    }
}
