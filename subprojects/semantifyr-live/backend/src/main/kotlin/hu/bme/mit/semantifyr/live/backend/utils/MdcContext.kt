/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.utils

import hu.bme.mit.semantifyr.logging.mdcContextWith
import kotlinx.coroutines.slf4j.MDCContext

fun withVerificationIdMdc(verificationId: String): MDCContext {
    return mdcContextWith("verificationId" to verificationId)
}

fun withSessionIdMdc(sessionId: String): MDCContext {
    return mdcContextWith("sessionId" to sessionId)
}
