/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Location } from '@semantifyr/editor-common'

export interface BackendInfo {
  id: string
  displayName: string
}

export interface PortfolioInfo {
  id: string
  displayName: string
  description: string
  available: boolean
  combined: boolean
  backends: BackendInfo[]
}

export interface PortfoliosResponse {
  portfolios: PortfolioInfo[]
  defaultPortfolio: string
}

export interface FlavorInfo {
  id: string
  displayName: string
  description: string
  languageId: string
  library: string | null
  fileName: string
  verificationCommand: string
  discoveryCommand: string
  validateWitnessCommand: string | null
  validateWitnessByCase: boolean
  compiledOxstsCommand?: string | null
}

export interface FlavorsResponse {
  flavors: FlavorInfo[]
}

export interface LibrariesResponse {
  builtin: string[]
  semantic: Record<string, string[]>
  sysml: string[]
}

export interface InfoResponse {
  uptime: string
  version: string
  commit: string
  activeSessions: number
  maxSessions: number
}

export type VerificationKind = 'Verify' | 'Validate'

export type VerificationState = 'Queued' | 'Running'

export interface ActiveVerificationInfo {
  verificationId: string
  portfolioId: string
  kind: VerificationKind
  state: VerificationState
  // ISO 8601 duration since start (e.g. "PT3.2S").
  elapsed: string
  // Present over the verificationsChanged channel; absent from the admin REST status.
  location?: Location
}

export interface SessionInfo {
  sessionId: string
  remoteIp: string
  flavorId: string
  kind: string
  // the language of the session's editor, SysML v2 for the OXSTS a SysML model maps to
  languageId: string
  uptime: string
  runningCount: number
  queuedCount: number
  workingDirectory: string
  activeVerifications: ActiveVerificationInfo[]
}

export interface AdminLoadResponse {
  activeSessions: number
  maxSessions: number
  runningVerifications: number
  queuedVerifications: number
  verificationPermits: number
  uptime: string
}

export interface AdminStatusResponse {
  sessions: SessionInfo[]
  load: AdminLoadResponse
}

export interface AdminSessionManagerConfigResponse {
  maxSessionsGlobal: number
}

export interface AdminVerificationConfigResponse {
  concurrency: number
  timeout: string
  maxPendingPerSession: number
}

export interface AdminWhoamiResponse {
  user: string | null
  grafana: string | null
  signIn: string | null
  signOut: string | null
}

export interface AdminPortfolioResponse {
  id: string
  backends: string[]
}

export interface AdminConfigResponse {
  sessionManager: AdminSessionManagerConfigResponse
  verification: AdminVerificationConfigResponse
  portfolios: AdminPortfolioResponse[]
}
