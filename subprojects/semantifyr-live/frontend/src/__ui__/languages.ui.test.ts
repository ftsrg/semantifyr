/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { LAMP_CASES } from './fake/defaults'
import { casesListed, editor, results, statesOf, test, toolbar } from './harness'


describe('the language switch', () => {
  test('offers SysML v2, Gamma and the Semantifyr Language, and opens a session of the language chosen', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/modeling-and-verification')
    await casesListed(page)

    expect(await toolbar(page).bar.getByRole('group', { name: 'Language' }).getByRole('button').allInnerTexts()).toEqual(['SysML v2', 'Gamma', 'Semantifyr'])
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
    }).toEqual([
      expect.stringMatching(/^None/),
      expect.stringMatching(/^Gamma/),
      expect.stringMatching(/^SysML v2/),
    ])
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
    const steps = results(page).initialization.getByRole('listitem')

    await expect.poll(async () => {
      return stepStates(page)
    }).toEqual(['done', 'done', 'done', 'current'])
    expect(await steps.allInnerTexts()).toEqual([
      expect.stringContaining('Connecting to'),
      expect.stringContaining('Starting the Gamma language server'),
      expect.stringContaining('Initializing the Gamma language server'),
      expect.stringContaining('Finding the verification cases'),
    ])
    expect(await results(page).rows.count()).toBe(0)
    release()

    await casesListed(page)
  })
})

interface Shown {
  initializing: string | null
  rows: string[]
  marks: string[]
  doubled: string[]
}

async function shown(page: Page): Promise<Shown> {
  return page.evaluate(() => {
    const stateOf = (classes: string[], prefix: string): string[] => {
      return classes.filter((name) => {
        return name.startsWith(prefix) && name !== `${prefix}outdated`
      }).map((name) => {
        return name.slice(prefix.length)
      })
    }
    const marks = [...document.querySelectorAll('[aria-label="Editor"] .verdict-glyph')].map((mark) => {
      return stateOf([...mark.classList], 'verdict-glyph-')
    })
    const initialization = document.querySelector<HTMLElement>('[aria-label="Initialization steps"]')
    return {
      initializing: initialization ? initialization.innerText : null,
      rows: [...document.querySelectorAll('[aria-label="Verification cases"] [role="row"]')].map((row) => {
        return stateOf([...row.classList], 'status-').join(' ')
      }).sort(),
      marks: marks.map((states) => {
        return states.join(' ')
      }).sort(),
      doubled: marks.filter((states) => {
        return states.length !== 1
      }).map((states) => {
        return states.join(' ')
      }),
    }
  })
}

async function marksAreTheCases(page: Page): Promise<void> {
  await expect.poll(async () => {
    return (await shown(page)).initializing
  }).toBeNull()
  await editor(page).tabs.first().click()
  await expect.poll(async () => {
    const now = await shown(page)
    expect(now.doubled).toEqual([])
    return now.marks.join(',') === now.rows.join(',')
  }).toBe(true)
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
