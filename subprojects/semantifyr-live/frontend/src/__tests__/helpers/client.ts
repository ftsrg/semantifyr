/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { CancellationToken, LspClient } from '../../lib/verification/runs'

export interface FakeClient {
  sendRequest: (method: string, params?: unknown, token?: CancellationToken) => Promise<unknown>
  sendNotification: LspClient['sendNotification']
}

// a fake answers untyped, as the wire does
export function clientOf(fake: FakeClient): LspClient {
  return fake as LspClient
}
