/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import hu.bme.mit.semantifyr.portfolios.StandardPortfolioProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Duration

class BackendModuleTest {

    @Test
    fun `the live verification timeout reaches the verifier`() {
        val config = BackendConfig().withEnv(mapOf("SEMANTIFYR_LIVE_VERIFY_TIMEOUT_SECONDS" to "180"))

        val settings = BackendModule(config).provideServerSettings(StandardPortfolioProvider())

        assertThat(settings.resolveTimeout()).isEqualTo(Duration.ofSeconds(180))
    }
}
