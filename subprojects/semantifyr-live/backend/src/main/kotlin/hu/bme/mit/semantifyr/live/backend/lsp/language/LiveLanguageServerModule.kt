/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.language

import com.google.inject.AbstractModule
import com.google.inject.Provides
import com.google.inject.Singleton
import hu.bme.mit.semantifyr.lang.ide.server.ServerSettings
import hu.bme.mit.semantifyr.lang.ide.server.concurrent.LockingRequestManager
import hu.bme.mit.semantifyr.lang.ide.server.concurrent.WorkManager
import hu.bme.mit.semantifyr.lang.ide.server.wire.ArtifactsLocation
import hu.bme.mit.semantifyr.lang.ide.server.wire.ServerSettingsPayload
import hu.bme.mit.semantifyr.live.backend.BackendConfig
import hu.bme.mit.semantifyr.live.backend.lsp.service.SessionRequestManager
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionContext
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionScope
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionScoped
import hu.bme.mit.semantifyr.live.backend.lsp.session.seededKeyProvider
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider

class LiveLanguageServerModule : AbstractModule() {

    override fun configure() {
        super.configure()
        bindScope(SessionScoped::class.java, SessionScope)
        bind(SessionContext::class.java)
            .toProvider(seededKeyProvider())
            .`in`(SessionScoped::class.java)
        bind(LockingRequestManager::class.java)
            .to(SessionRequestManager::class.java)
            .`in`(SessionScoped::class.java)
        bind(WorkManager::class.java)
            .`in`(SessionScoped::class.java)
    }

    @Provides
    @Singleton
    fun provideServerSettings(config: BackendConfig, portfolioProvider: PortfolioProvider): ServerSettings {
        return ServerSettings(portfolioProvider).apply {
            apply(
                ServerSettingsPayload(
                    null,
                    config.verification.timeout.inWholeSeconds,
                    null,
                    ServerSettingsPayload.Artifacts(ArtifactsLocation.WORKSPACE, null),
                    null,
                ),
            )
        }
    }
}
