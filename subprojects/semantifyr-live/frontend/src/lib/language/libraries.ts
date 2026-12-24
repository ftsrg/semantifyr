/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { LibraryDocuments } from '../api/lspExtensions'
import { libraryUriOf, sysmlLibraryPathOf } from '../session/readOnlyDocuments'
import type { LibraryDocument } from './types'

const STANDARD_LIBRARY_ORDER = [
  'Kernel Libraries/',
  'Systems Library/',
  'Domain Libraries/',
]

function standardRankOf(uri: string): number {
  const file = sysmlLibraryPathOf(uri) ?? ''
  const rank = STANDARD_LIBRARY_ORDER.findIndex((prefix) => {
    return file.startsWith(prefix)
  })
  return rank === -1 ? STANDARD_LIBRARY_ORDER.length : rank
}

export function libraryDocumentsOf(listed: LibraryDocuments, standardWorkerUris: readonly string[]): readonly LibraryDocument[] {
  const standard = standardWorkerUris
    .map((uri) => {
      return libraryUriOf(uri)
    })
    .sort((first, second) => {
      return standardRankOf(first) - standardRankOf(second) || first.localeCompare(second)
    })
  return [
    ...standard.map((uri): LibraryDocument => {
      return { kind: 'standard-library', uri, languageId: 'sysml' }
    }),
    ...listed.builtin.map((uri): LibraryDocument => {
      return { kind: 'library', uri: libraryUriOf(uri), languageId: 'oxsts' }
    }),
    ...listed.semantic.map((uri): LibraryDocument => {
      return { kind: 'semantic-library', uri: libraryUriOf(uri), languageId: 'oxsts' }
    }),
  ]
}

