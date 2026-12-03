/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { LanguageRuntime } from '../language/types'
import { derivedUriOf, fileNameOf, fileUriOfLibrary, LIBRARY_SCHEME, libraryUriOf } from '../session/readOnlyDocuments'
import { OXSTS_EXTENSION } from './files'
import type { ReadOnlyDocument } from './documentTabs'
import type { Live } from './live'

export const MODEL_OXSTS_TAB_ID = 'model-oxsts'

// KerML files of the SysML library read as SysML, which the editor knows
function languageOf(fileName: string, languageId: string): string {
  return fileName.endsWith('.kerml') || fileName.endsWith('.sysml') ? 'sysml' : languageId
}

export function libraryTabOf(uri: string, languageId: string): ReadOnlyDocument {
  const fileUri = uri.startsWith(`${LIBRARY_SCHEME}:`) ? fileUriOfLibrary(uri) : uri
  const libraryUri = libraryUriOf(fileUri)
  return {
    id: libraryUri,
    label: decodeURIComponent(fileNameOf(fileUri)),
    uri: libraryUri,
    languageId: languageOf(fileNameOf(fileUri), languageId),
  }
}

function modelOxstsTabOf(modelLabel: string, text: string): ReadOnlyDocument {
  const label = modelLabel.replace(/\.[^.]*$/, OXSTS_EXTENSION)
  return {
    id: MODEL_OXSTS_TAB_ID,
    label,
    uri: derivedUriOf(MODEL_OXSTS_TAB_ID, label),
    languageId: 'oxsts',
    banner: `The Semantifyr model that ${modelLabel} compiles to. It follows your edits.`,
    text,
  }
}

export function modelOxstsText(text: string | null, message: string | null | undefined): string {
  return text ?? `// ${message ?? 'The Semantifyr model shows once the model compiles.'}\n`
}

export function openModelOxsts(live: Live, runtime: LanguageRuntime, modelLabel: string): void {
  const document = runtime.modelOxsts.get()
  live.tabs.open(modelOxstsTabOf(modelLabel, modelOxstsText(document?.text ?? null, document?.message)))
}
