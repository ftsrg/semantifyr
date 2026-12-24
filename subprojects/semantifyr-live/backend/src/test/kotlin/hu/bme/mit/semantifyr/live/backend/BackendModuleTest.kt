/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings
import hu.bme.mit.semantifyr.lang.ide.server.VerificationSetup
import hu.bme.mit.semantifyr.live.backend.testing.testInjector
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.ide.server.ILanguageServerAccess
import org.junit.jupiter.api.Test
import org.mockito.kotlin.mock
import java.time.Duration

class BackendModuleTest {

    @Test
    fun `the live verification timeout reaches the verifier`() {
        val config = BackendConfig().withEnv(mapOf("SEMANTIFYR_LIVE_VERIFY_TIMEOUT_SECONDS" to "180"))

        val settings = testInjector(config).getInstance(ServerSettings::class.java)

        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(180))
    }

    @Test
    fun `a session runs only the portfolios live offers`() {
        val settings = testInjector().getInstance(ServerSettings::class.java)

        assertThat(settings.resolveVerification("nuxmv-${NuxmvConfig.KInductionInvar.id}", mock<ILanguageServerAccess>()))
            .isInstanceOf(VerificationSetup.UnknownPortfolio::class.java)
    }
}
