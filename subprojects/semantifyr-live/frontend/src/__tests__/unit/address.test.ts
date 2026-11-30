/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect, it, vi } from 'vitest'
import { encodeCompressedBase64Url, liveEditorUrl, liveExampleUrl } from '@semantifyr/editor-common'

import { findExample } from '../../examples'
import { presentationOf } from '../../lib/language/presentation'
import type { LspClient } from '../../lib/verification/runs'
import { fixedFrame, frameColorMode, historyChangeOf, readAddress, resolveAddress } from '../../lib/workspace/address'
import { servedExamples } from '../../servedExamples'
import { exampleTitle } from '../../texts'
import { fakeRegistry, fakeRuntime, testFlavors } from '../helpers/live'

vi.mock('vscode', () => {
  return {}
})

vi.mock('../../lib/session/monaco', () => {
  return {}
})

const silent: LspClient = {
  sendRequest: async () => {
    return null
  },
  sendNotification: () => {},
}

async function resolved(address: string) {
  const registry = fakeRegistry(testFlavors(), (flavor) => {
    return fakeRuntime(flavor, silent)
  })
  return resolveAddress(readAddress(address), registry, 'sysml')
}

describe('an address', () => {
  it.each(Object.entries(servedExamples).flatMap(([language, examples]) => {
    return examples.map((example) => {
      return [new URL(liveExampleUrl('https://live.invalid/', language, example.id)).pathname, language, example] as const
    })
  }))('of the served example %s opens that example, titled by its label, with no problem', async (address, language, example) => {
    const opened = await resolved(address)

    expect(opened).toMatchObject({ flavor: { languageId: language }, example: { id: example.id }, problem: null })
    expect(exampleTitle(opened.example.label, presentationOf(opened.flavor.languageId).name)).toBe(exampleTitle(example.label, presentationOf(language).name))
  })

  it('opens SysML v2 with the level crossing when it names nothing', async () => {
    const opened = await resolved('/')

    expect(opened.flavor.id).toBe('sysml')
    expect(opened.example.id).toBe('level-crossing')
    expect(opened.problem).toBeNull()
  })

  it('opens the language and the example its path names', async () => {
    expect(await resolved('/gamma/crossroads')).toMatchObject({ flavor: { id: 'gamma' }, example: { id: 'crossroads' }, shared: false, problem: null })
    expect(await resolved('/language')).toMatchObject({ flavor: { id: 'oxsts' }, example: { id: 'level-crossing' } })
  })

  it('opens the flavour its library names, the example keeping its plain name', async () => {
    expect(await resolved('/language/crossroads?library=gamma')).toMatchObject({ flavor: { id: 'oxsts-with-gamma-library' }, example: { id: 'crossroads' }, problem: null })
    expect(await resolved('/language/level-crossing?library=sysml')).toMatchObject({ flavor: { id: 'oxsts-with-sysml-library' }, example: { id: 'level-crossing' } })
  })

  it('says which name it did not find and what it opened in its place', async () => {
    expect(await resolved('/kerml/level-crossing')).toMatchObject({ flavor: { id: 'sysml' }, example: { id: 'level-crossing' }, problem: { kind: 'language', requested: 'kerml' } })
    expect(await resolved('/oxsts/modeling-and-verification')).toMatchObject({ flavor: { id: 'sysml' }, example: { id: 'level-crossing' }, problem: { kind: 'language', requested: 'oxsts' } })
    expect(await resolved('/language/crossroads?library=uml')).toMatchObject({ flavor: { id: 'oxsts' }, example: { id: 'level-crossing' }, problem: { kind: 'library', requested: 'uml' } })
    expect(await resolved('/gamma/level-crosing')).toMatchObject({ flavor: { id: 'gamma' }, example: { id: 'level-crossing' }, problem: { kind: 'example', requested: 'level-crosing' } })
  })

  it('takes a path longer than a language and an example for an unknown example', async () => {
    expect(await resolved('/sysml/level-crossing/extra')).toMatchObject({ flavor: { id: 'sysml' }, example: { id: 'level-crossing' }, problem: { kind: 'example', requested: 'level-crossing/extra' } })
  })

  it('is a history entry of its own for a switch to an example, and takes the entry of a file or a shared model', () => {
    expect(historyChangeOf('https://live.example/sysml/level-crossing', 'https://live.example/gamma/level-crossing', false)).toBe('push')
    expect(historyChangeOf('https://live.example/sysml/level-crossing', 'https://live.example/sysml', true)).toBe('replace')
    expect(historyChangeOf('https://live.example/sysml/level-crossing#case=a', 'https://live.example/sysml/level-crossing', false)).toBeNull()
  })

  it('gives only an embedded frame a fixed size', () => {
    expect(fixedFrame(readAddress('/gamma/level-crossing?view=embed&frame=fixed'))).toBe(true)
    expect(fixedFrame(readAddress('/language?view=edit-only&frame=fixed'))).toBe(true)
    expect(fixedFrame(readAddress('/language?frame=fixed'))).toBe(false)
    expect(fixedFrame(readAddress('/language?view=embed'))).toBe(false)
  })

  it('gives only an embedded frame the colour mode of its page', () => {
    expect(frameColorMode(readAddress('/language?view=embed&theme=dark'))).toBe('dark')
    expect(frameColorMode(readAddress('/language?view=edit-only&theme=light'))).toBe('light')
    expect(frameColorMode(readAddress('/language?theme=dark'))).toBeNull()
    expect(frameColorMode(readAddress('/language?view=embed'))).toBeNull()
  })

  it('opens the model of its fragment as a shared model, or as an edit of the example its path names', async () => {
    const model = await encodeCompressedBase64Url('package edited')

    expect(await resolved(`/language#model=${model}`)).toMatchObject({ flavor: { id: 'oxsts' }, text: 'package edited', shared: true, replace: true })
    expect(await resolved(`/language/extending-the-library#model=${model}`)).toMatchObject({ example: { id: 'extending-the-library' }, text: 'package edited', shared: false })
    expect(await resolved('/language#model=garbled')).toMatchObject({ shared: false, text: findExample(testFlavors()[0], 'level-crossing')?.code, problem: { kind: 'model' } })
  })

  it('carries the selected case and the verdicts apart, and the case alone when there are no verdicts', async () => {
    const verdicts = await encodeCompressedBase64Url(JSON.stringify([['a', 'failed']]))

    expect((await resolved(`/language#case=a&verdicts=${verdicts}`)).results).toEqual({ selectedCase: 'a', verdicts: new Map([['a', 'failed']]) })
    expect(await resolved('/language#case=b')).toMatchObject({ selectedCase: 'b' })
    expect(await resolved('/language#verdicts=garbled')).toMatchObject({ problem: { kind: 'results' } })
  })

  it('is what a share link of an untouched example with its results builds', async () => {
    const link = await liveEditorUrl('https://live.semantifyr.org/', { language: 'oxsts', example: 'crossroads', library: 'gamma', case: 'a', verdicts: [['a', 'passed']] })

    expect(await resolved(link)).toMatchObject({ flavor: { id: 'oxsts-with-gamma-library' }, example: { id: 'crossroads' }, shared: false, results: { selectedCase: 'a' } })
  })
})
