/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings
import hu.bme.mit.semantifyr.portfolios.StandardPortfolioProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

class PortfolioRegistryTest {

    @Test
    fun `the portfolios are described as the environment the verifications run in can run them`() {
        val environment = mock<ExecutionEnvironment> {
            on {
                availability(any())
            } doReturn AvailabilityReport.Unavailable("not in the verification environment", listOf("Install it there."))
        }
        val serverSettings = mock<ServerSettings> {
            on {
                resolveExecutionEnvironment()
            } doReturn environment
        }

        val response = PortfolioRegistry(StandardPortfolioProvider(), serverSettings).describe()

        assertThat(
            response.portfolios.map {
                it.unavailable?.hints
            },
        ).isNotEmpty.allSatisfy {
            assertThat(it).containsExactly("Install it there.")
        }
    }
}
