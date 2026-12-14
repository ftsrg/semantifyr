/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.language

import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings
import hu.bme.mit.semantifyr.live.backend.Language
import hu.bme.mit.semantifyr.live.backend.testing.testFlavor
import hu.bme.mit.semantifyr.live.backend.testing.testInjector
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class LiveLanguageServiceRegistryTest {

    @Test
    fun `every language verifies with the settings the portfolios are described with`() {
        val injector = testInjector()
        val registry = injector.getInstance(LanguageServiceRegistry::class.java)

        for (language in Language.entries) {
            assertThat(registry.injectorFor(testFlavor(language = language)).getInstance(ServerSettings::class.java))
                .describedAs(language.name)
                .isSameAs(injector.getInstance(ServerSettings::class.java))
        }
    }
}
