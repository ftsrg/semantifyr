/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.language

import hu.bme.mit.semantifyr.live.backend.testing.emptyGlobalsModule
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class LiveGammaLanguageSetupTest {

    private fun gammaServices(): LanguageServices {
        LiveOxstsLanguageSetup(emptyGlobalsModule()).createInjectorAndDoEMFRegistration()
        val oxstsInjector = OxstsStandaloneSetup().createInjectorWithoutGlobalRegistration()
        return LiveGammaLanguageSetup(oxstsInjector, emptyGlobalsModule())
            .createInjectorAndDoEMFRegistration()
            .getInstance(LanguageServices::class.java)
    }

    @Test
    fun `the services built for Gamma hold the standard library`() {
        val services = gammaServices()

        assertThat(services.builtinLibrary.extractedLibraryPath.resolve("standard.semantifyr")).isRegularFile()
    }

    @Test
    fun `the services built for Gamma open completion after a navigation alone`() {
        val services = gammaServices()

        assertThat(services.serverCapabilities(emptyList()).completionProvider.triggerCharacters).containsExactly(".")
    }
}
