/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { ActiveVerificationInfo, SessionInfo } from './types'
import type { LspClient } from '../verification/runs'

// Keep in sync with the backend's SemantifyrLiveMethods.
export const SemantifyrLiveMethods = {
  SESSION_INFO: 'semantifyr/live/session/info',
  READ_DOCUMENT: 'semantifyr/live/session/document/read',
  LIBRARY_DOCUMENTS: 'semantifyr/live/session/library/documents',
  VERIFICATIONS_CHANGED: 'semantifyr/live/session/verification/changed',
} as const

export interface VerificationsChangedParams {
  active?: ActiveVerificationInfo[]
}

export interface ReadDocumentParams {
  uri: string
}

export interface ReadDocumentResult {
  text: string | null
}

export interface LibraryDocuments {
  builtin: string[]
  semantic: string[]
}

export type NotificationListenerRegistrar = (
  method: string,
  listener: (params: unknown) => void,
) => () => void

export class SemantifyrLiveApi {
  private readonly getClient: () => LspClient | undefined
  private readonly addNotificationListener: NotificationListenerRegistrar

  constructor(
    getClient: () => LspClient | undefined,
    addNotificationListener: NotificationListenerRegistrar,
  ) {
    this.getClient = getClient
    this.addNotificationListener = addNotificationListener
  }

  async getSessionInfo(): Promise<SessionInfo | null> {
    const client = this.getClient()
    if (!client) {
      return null
    }
    return (await client.sendRequest(SemantifyrLiveMethods.SESSION_INFO)) as SessionInfo
  }

  async readDocument(uri: string): Promise<string | null> {
    const client = this.getClient()
    if (!client) {
      return null
    }
    const params: ReadDocumentParams = { uri }
    const result = (await client.sendRequest(SemantifyrLiveMethods.READ_DOCUMENT, params)) as ReadDocumentResult | null
    return result?.text ?? null
  }

  async libraryDocuments(): Promise<LibraryDocuments | null> {
    const client = this.getClient()
    if (!client) {
      return null
    }
    return (await client.sendRequest(SemantifyrLiveMethods.LIBRARY_DOCUMENTS)) as LibraryDocuments
  }

  onVerificationsChanged(handler: (params: VerificationsChangedParams) => void): () => void {
    return this.addNotificationListener(SemantifyrLiveMethods.VERIFICATIONS_CHANGED, (params) => {
      handler((params as VerificationsChangedParams | undefined) ?? { active: [] })
    })
  }
}
