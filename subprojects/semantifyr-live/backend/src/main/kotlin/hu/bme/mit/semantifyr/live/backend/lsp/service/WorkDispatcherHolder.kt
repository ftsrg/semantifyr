/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.service

import com.google.inject.Inject
import com.google.inject.Singleton
import hu.bme.mit.semantifyr.live.backend.BackendConfig
import kotlinx.coroutines.Dispatchers

@Singleton
class WorkDispatcherHolder @Inject constructor(
    backendConfig: BackendConfig,
) {
    val language = Dispatchers.IO.limitedParallelism(Runtime.getRuntime().availableProcessors())

    val verification = Dispatchers.IO.limitedParallelism(backendConfig.verification.concurrency)
}
