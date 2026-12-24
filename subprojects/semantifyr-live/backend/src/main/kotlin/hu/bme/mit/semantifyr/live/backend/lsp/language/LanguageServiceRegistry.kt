/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.language

import com.google.inject.AbstractModule
import com.google.inject.Inject
import com.google.inject.Injector
import com.google.inject.Module
import com.google.inject.Singleton
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings
import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.Flavor
import hu.bme.mit.semantifyr.live.backend.Language
import hu.bme.mit.semantifyr.live.backend.lsp.service.WorkDispatcherHolder
import hu.bme.mit.semantifyr.live.backend.lsp.session.VerificationExecutor
import hu.bme.mit.semantifyr.live.backend.lsp.session.VerificationManager
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import io.micrometer.core.instrument.MeterRegistry

interface LanguageServiceRegistry {
    fun forFlavor(flavor: Flavor): LanguageServices
    fun injectorFor(flavor: Flavor): Injector
}

@Singleton
class LiveLanguageServiceRegistry @Inject constructor(
    backendConfig: BackendConfig,
    verificationManager: VerificationManager,
    verificationExecutor: VerificationExecutor,
    workDispatcherHolder: WorkDispatcherHolder,
    registry: MeterRegistry,
    serverSettings: ServerSettings,
) : LanguageServiceRegistry {

    private val globalsModule: Module = object : AbstractModule() {
        override fun configure() {
            bind(BackendConfig::class.java).toInstance(backendConfig)
            bind(VerificationManager::class.java).toInstance(verificationManager)
            bind(VerificationExecutor::class.java).toInstance(verificationExecutor)
            bind(WorkDispatcherHolder::class.java).toInstance(workDispatcherHolder)
            bind(MeterRegistry::class.java).toInstance(registry)
            bind(ServerSettings::class.java).toInstance(serverSettings)
        }
    }

    private val oxstsInjector = LiveOxstsLanguageSetup(globalsModule).createInjectorAndDoEMFRegistration()

    // injector to be used from the Frontends
    private val plainOxstsInjector = OxstsStandaloneSetup().createInjectorWithoutGlobalRegistration()

    private val gammaInjector = LiveGammaLanguageSetup(plainOxstsInjector, globalsModule).createInjectorAndDoEMFRegistration()

    private val oxsts = oxstsInjector.getInstance(LanguageServices::class.java)
    private val gamma = gammaInjector.getInstance(LanguageServices::class.java)

    override fun forFlavor(flavor: Flavor): LanguageServices {
        return when (flavor.language) {
            Language.Oxsts -> oxsts
            Language.Gamma -> gamma
        }
    }

    override fun injectorFor(flavor: Flavor): Injector {
        return when (flavor.language) {
            Language.Oxsts -> oxstsInjector
            Language.Gamma -> gammaInjector
        }
    }
}
