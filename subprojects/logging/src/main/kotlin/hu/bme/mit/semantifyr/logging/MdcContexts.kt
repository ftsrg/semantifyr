/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.logging

import kotlinx.coroutines.slf4j.MDCContext
import org.slf4j.MDC

fun mdcContextWith(vararg entries: Pair<String, String>): MDCContext {
    return MDCContext(MDC.getCopyOfContextMap().orEmpty() + entries)
}
