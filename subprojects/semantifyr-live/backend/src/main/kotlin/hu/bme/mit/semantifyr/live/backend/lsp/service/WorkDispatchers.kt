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
class WorkDispatchers(
    languageParallelism: Int,
    verificationParallelism: Int,
) {
    @Inject
    constructor(backendConfig: BackendConfig) : this(Runtime.getRuntime().availableProcessors(), backendConfig.verification.concurrency)

    val language = Dispatchers.IO.limitedParallelism(languageParallelism)

    // Separate from the language view, so running verifications never take a language thread
    val verification = Dispatchers.IO.limitedParallelism(verificationParallelism)
}
