/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { LibraryDocuments } from '../api/lspExtensions'
import { fileUriOfLibrary, libraryUriOf } from '../session/readOnlyDocuments'
import type { LibraryDocument } from './types'

// The SysML standard library is the worker's, served beside it; the page reads it by this prefix
export const SYSML_LIBRARY_PREFIX = 'file:///sysml-library/'

const STANDARD_LIBRARY_ORDER = [
  'Kernel Libraries/',
  'Systems Library/',
  'Domain Libraries/',
]

function standardRankOf(uri: string): number {
  const file = decodeURIComponent(uri.slice(SYSML_LIBRARY_PREFIX.length))
  const rank = STANDARD_LIBRARY_ORDER.findIndex((prefix) => {
    return file.startsWith(prefix)
  })
  return rank === -1 ? STANDARD_LIBRARY_ORDER.length : rank
}

export function libraryDocumentsOf(listed: LibraryDocuments, standardWorkerUris: readonly string[]): readonly LibraryDocument[] {
  const standard = standardWorkerUris
    .map((uri) => {
      return fileUriOfLibrary(libraryUriOf(uri))
    })
    .sort((first, second) => {
      return standardRankOf(first) - standardRankOf(second) || first.localeCompare(second)
    })
  return [
    ...standard.map((uri): LibraryDocument => {
      return { kind: 'standard-library', uri, languageId: 'sysml' }
    }),
    ...listed.builtin.map((uri): LibraryDocument => {
      return { kind: 'library', uri, languageId: 'oxsts' }
    }),
    ...listed.semantic.map((uri): LibraryDocument => {
      return { kind: 'semantic-library', uri, languageId: 'oxsts' }
    }),
  ]
}

export async function readSysmlLibrary(uri: string, origin: string): Promise<string | null> {
  const response = await fetch(`${origin}/sysml-worker/library/${uri.slice(SYSML_LIBRARY_PREFIX.length)}`)
  return response.ok ? response.text() : null
}
