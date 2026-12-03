/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect, it, vi } from 'vitest'
import { libraryDocumentsOf } from '../../lib/language/libraries'

// Goal: the read-only documents offered are the library documents the servers list, the worker's named as the page reads them

vi.mock('vscode', () => {
  return {}
})

vi.mock('../../lib/session/monaco', () => {
  return {}
})

vi.mock('monaco-editor', () => {
  return {}
})

describe('the library documents of a language', () => {
  it('names the worker\'s standard library as the page reads it, the kernel first, before the session\'s libraries', () => {
    const listed = {
      builtin: [
        'file:///workspace/.semantifyr/builtin/standard.semantifyr',
      ],
      semantic: [
        'file:///workspace/Library/States.semantifyr',
      ],
    }
    const worker = [
      `${window.location.origin}/sysml-worker/library/Verification.sysml`,
      `${window.location.origin}/sysml-worker/library/Systems%20Library/States.sysml`,
      `${window.location.origin}/sysml-worker/library/Kernel%20Libraries/Kernel%20Data%20Type%20Library/ScalarValues.kerml`,
    ]

    expect(libraryDocumentsOf(listed, worker).map((library) => {
      return `${library.kind} ${library.uri} ${library.languageId}`
    })).toEqual([
      'standard-library file:///sysml-library/Kernel%20Libraries/Kernel%20Data%20Type%20Library/ScalarValues.kerml sysml',
      'standard-library file:///sysml-library/Systems%20Library/States.sysml sysml',
      'standard-library file:///sysml-library/Verification.sysml sysml',
      'library file:///workspace/.semantifyr/builtin/standard.semantifyr oxsts',
      'semantic-library file:///workspace/Library/States.semantifyr oxsts',
    ])
  })
})
