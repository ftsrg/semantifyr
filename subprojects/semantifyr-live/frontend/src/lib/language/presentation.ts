/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { LANGUAGES } from '../../texts'
import type { FlavorInfo } from '../api/types'
import { InitializationSteps, type InitializationStepDefinition } from '../stores/initialization'

export interface LanguagePresentation {
  name: string
  server: string
}

// The order of the language switch; a language the server adds later goes after these
export const LANGUAGE_ORDER = [
  'sysml',
  'gamma',
  'oxsts',
]

export function presentationOf(languageId: string): LanguagePresentation {
  const texts = LANGUAGES[languageId]
  return texts ? { name: texts.name, server: texts.server } : { name: languageId, server: `the ${languageId} language server` }
}

// a flavor whose library is its own language's adds none
export function libraryOf(flavor: Pick<FlavorInfo, 'languageId' | 'library'>): string | null {
  return flavor.library === flavor.languageId ? null : flavor.library
}

export function libraryNameOf(flavor: Pick<FlavorInfo, 'languageId' | 'library'>): string | null {
  const library = libraryOf(flavor)
  return library === null ? null : presentationOf(library).name
}

export function hostOf(backendUrl: string): string {
  try {
    return new URL(backendUrl).host
  } catch {
    return backendUrl
  }
}

export function initializationStepsOf(languageId: string, backendUrl: string): InitializationStepDefinition[] {
  const presentation = presentationOf(languageId)
  return [
    { ...InitializationSteps.connect, label: `Connecting to ${hostOf(backendUrl)}` },
    { ...InitializationSteps.server, label: `Starting ${presentation.server}` },
    { ...InitializationSteps.initialize, label: `Initializing ${presentation.server}` },
    InitializationSteps.cases,
  ]
}
