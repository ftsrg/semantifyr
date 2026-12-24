/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.StateReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.testing.GammaCorpus
import hu.bme.mit.semantifyr.frontends.gamma.testing.GammaFrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Portfolios
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class GammaLibraryVariantTest {
    private val helper = GammaFrontendTestHelper()
    private val artifactRoot = GammaFrontendTestHelper.testArtifactRoot(GammaLibraryVariantTest::class.java)

    @Test
    suspend fun `a library that lets a run come before a reset changes the verdict and the Gamma trace alone`() {
        val case = helper.discoverInWorkspace(GammaCorpus.semantics, "ControlSpecifications.gamma").single {
            it.declaration.name == "AMessageNamedForARunAndAResetRunningTheComponentUnreachable"
        }
        val libraryPath = helper.writeLibraryVariant(
            artifactRoot.resolve("library"),
            "Asynchronous.semantifyr",
            DEFAULT_PRECEDENCE,
            RUN_BEFORE_RESET,
        )
        val frontend = helper.buildFrontend(
            portfolio = Portfolios.SmartFull,
            outputDirectory = artifactRoot,
            libraryPath = libraryPath,
        )

        val result = helper.checkVerificationCase(frontend, case, VerificationVerdict.Passed)

        val lastStep = requireNotNull(result.witness).gammaTrace.steps.last()
        assertThat(
            lastStep.asserts.filterIsInstance<StateReferenceExpression>().map {
                it.state.name
            },
        ).containsExactly("Ran")
    }

    companion object {
        private val DEFAULT_PRECEDENCE = """
            pred resets(queue: MessageQueue, message: Message) {
                controls(queue, message, function)
                function == ControlFunction::Reset
                !clears(queue, message)
                !clearsOthers(queue, message)
            }

            pred runs(queue: MessageQueue, message: Message) {
                controls(queue, message, function)
                function == ControlFunction::RunOnce
                !resets(queue, message)
        """.trimIndent()

        private val RUN_BEFORE_RESET = """
            pred resets(queue: MessageQueue, message: Message) {
                controls(queue, message, function)
                function == ControlFunction::Reset
                !runs(queue, message)
                !clears(queue, message)
                !clearsOthers(queue, message)
            }

            pred runs(queue: MessageQueue, message: Message) {
                controls(queue, message, function)
                function == ControlFunction::RunOnce
        """.trimIndent()
    }
}
