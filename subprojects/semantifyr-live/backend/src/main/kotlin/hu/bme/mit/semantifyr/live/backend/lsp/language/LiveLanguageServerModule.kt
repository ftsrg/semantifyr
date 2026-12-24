/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.language

import com.google.inject.AbstractModule
import hu.bme.mit.semantifyr.lang.ide.server.concurrent.LockingRequestManager
import hu.bme.mit.semantifyr.lang.ide.server.concurrent.WorkManager
import hu.bme.mit.semantifyr.live.backend.lsp.service.SessionRequestManager
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionContext
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionScope
import hu.bme.mit.semantifyr.live.backend.lsp.session.SessionScoped
import hu.bme.mit.semantifyr.live.backend.lsp.session.seededKeyProvider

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
}
