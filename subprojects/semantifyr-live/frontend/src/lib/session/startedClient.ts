/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { MonacoLanguageClient } from 'monaco-languageclient'
import type { LanguageClientWrapper } from 'monaco-languageclient/lcwrapper'

export function startedClientOf(wrapper: LanguageClientWrapper): MonacoLanguageClient {
  const client = wrapper.getLanguageClient()
  if (client === undefined) {
    throw new Error('The language client has not started')
  }
  return client
}
