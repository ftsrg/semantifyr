/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend

import com.google.inject.Singleton
import kotlin.time.Clock
import kotlin.time.Duration

@Singleton
class ServerStatus {

    private val startedAt = Clock.System.now()

    val uptime: Duration
        get() = Clock.System.now() - startedAt
}
