/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

interface BackendExecutor {

    fun checkAvailability(): AvailabilityReport
    fun prepare() {
    }

}
