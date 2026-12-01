/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.lsp.session

import com.google.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlin.time.TimeSource

@SessionScoped
class SessionRunContext @Inject constructor() {
    val coroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val startMark = TimeSource.Monotonic.markNow()
}
