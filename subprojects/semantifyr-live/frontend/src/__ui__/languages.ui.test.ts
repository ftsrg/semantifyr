/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { LANGUAGE_ORDER, libraryNameOf } from '../lib/language/presentation'
import { LANGUAGES, LIBRARY } from '../texts'
import { FLAVORS, LAMP_CASES } from './fake/defaults'
import { casesListed, editor, results, statesOf, test, toolbar } from './harness'

describe('the language switch', () => {
  test('offers SysML v2, Gamma and the Semantifyr Language, and opens a session of the language chosen', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/modeling-and-verification')
    await casesListed(page)

    expect(await toolbar(page).bar.getByRole('group', { name: 'Language' }).getByRole('button').allInnerTexts()).toEqual(LANGUAGE_ORDER.map((languageId) => {
      return LANGUAGES[languageId]!.name
    }))
    await toolbar(page).language('Gamma').click()

    await casesListed(page)
    expect((await ui.backend.openSession()).flavorId).toBe('gamma')
    expect(ui.backend.session(0).closed).not.toBeNull()
  })

  test('lists the libraries under the Semantifyr Language, and a flavour opens its own session', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/modeling-and-verification')
    await casesListed(page)

    await toolbar(page).library.click()
    await expect.poll(async () => {
      return page.getByRole('menuitem').allInnerTexts()
    }).toEqual(FLAVORS.flavors.filter((flavor) => {
      return flavor.languageId === 'oxsts'
    }).map((flavor) => {
      return expect.stringMatching(new RegExp(`^${libraryNameOf(flavor) ?? LIBRARY.none}`))
    }))
    await page.getByRole('menuitem', { name: /SysML v2's semantics/ }).click()

    await casesListed(page)
    expect((await ui.backend.openSession()).flavorId).toBe('oxsts-with-sysml-library')
  })
})

describe('initialization', () => {
  test('shows its steps, each ending in turn, and lists the cases only once it is over', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    let release = (): void => {}
    const discovered = new Promise<void>((resolve) => {
      release = resolve
    })
    ui.backend.answer('discover', async (_request, stated) => {
      await discovered
      return stated()
    })
    const page = await ui.open('/gamma/level-crossing')

    await expect.poll(async () => {
      return stepStates(page)
    }).toEqual(['done', 'done', 'done', 'current'])
    expect(await results(page).rows.count()).toBe(0)
    release()

    await casesListed(page)
  })
})

interface Shown {
  initializing: boolean
  rows: string[]
  marks: string[]
  doubled: string[]
}

async function shown(page: Page): Promise<Shown> {
  const marks = await statesOf(editor(page).marks, 'verdict-glyph-')
  return {
    initializing: await results(page).initialization.count() > 0,
    rows: (await statesOf(results(page).rows, 'status-')).sort(),
    marks: [...marks].sort(),
    doubled: marks.filter((states) => {
      return states.split(' ').filter(Boolean).length !== 1
    }),
  }
}

async function marksAreTheCases(page: Page): Promise<void> {
  await expect.poll(async () => {
    return (await shown(page)).initializing
  }).toBe(false)
  await editor(page).tabs.first().click()
  await expect.poll(async () => {
    const now = await shown(page)
    return now.marks.join(',') === now.rows.join(',')
  }).toBe(true)
  expect((await shown(page)).doubled).toEqual([])
}

describe('a switch', () => {
  test('made before the first discovery answered ends with the cases of the language switched to', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    let release = (): void => {}
    const discovered = new Promise<void>((resolve) => {
      release = resolve
    })
    ui.backend.answer('discover', async (request, stated) => {
      if (request.session.flavorId === 'oxsts') {
        await discovered
      }
      return stated()
    })
    const page = await ui.open('/language/modeling-and-verification', { height: 5800 })
    await expect.poll(async () => {
      return stepStates(page)
    }).toEqual(['done', 'done', 'done', 'current'])

    await toolbar(page).language('Gamma').click()
    release()

    await casesListed(page)
    await marksAreTheCases(page)
  })

  test('after a run leaves in the margin the marks of the shown model alone, there and back', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/level-crossing', { height: 5800 })
    await casesListed(page)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return (await shown(page)).marks
    }).toEqual(['failed', 'passed'])

    await toolbar(page).language('SysML v2').click()
    await casesListed(page)
    await marksAreTheCases(page)

    await page.goBack()
    await casesListed(page)
    await marksAreTheCases(page)
  })

  test('from a read-only document leaves in the margin the marks of the model alone', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/level-crossing', { height: 5800 })
    await casesListed(page)
    await page.getByRole('button', { name: 'Read-only documents' }).click()
    await page.getByRole('group', { name: /library/ }).getByRole('button').first().click()

    await toolbar(page).language('Gamma').click()
    await casesListed(page)

    await marksAreTheCases(page)
  })
})

async function stepStates(page: Page): Promise<string[]> {
  const steps = results(page).initialization.getByRole('listitem')
  const states = await statesOf(steps, 'is-')
  const current = await steps.evaluateAll((elements: Element[]) => {
    return elements.map((element) => {
      return element.getAttribute('aria-current') === 'step'
    })
  })
  return states.map((state, index) => {
    return current[index] ? 'current' : state
  })
}
