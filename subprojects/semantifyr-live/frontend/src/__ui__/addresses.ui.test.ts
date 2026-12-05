/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { encodeCompressedBase64Url } from '@semantifyr/editor-common'
import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { LAMP_CASES } from './fake/defaults'
import { casesListed, editor, servedExample, test, titleOf, toolbar } from './harness'

function pathOf(page: Page): string {
  const url = new URL(page.url())
  return `${url.pathname}${url.search}`
}

async function chooseExample(page: Page, label: string): Promise<void> {
  await toolbar(page).example.click()
  await page.getByRole('menuitem', { name: new RegExp(`^${label}`) }).click()
}

describe('the first screen', () => {
  test('opens the level crossing in SysML v2 on the bare address, with a SysML session', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/')

    await expect.poll(async () => {
      return page.title()
    }).toBe(titleOf('sysml', 'level-crossing'))
    const session = await ui.backend.openSession()
    expect(session.query.get('language')).toBe('sysml')
    expect(session.query.get('kind')).toBe('full')
    expect(pathOf(page)).toBe('/')
    await casesListed(page)
  })

  test('opens the language, the flavour and the example the address names, with no banner over it', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/crossroads?library=gamma')

    await expect.poll(async () => {
      return page.title()
    }).toBe(titleOf('gamma', 'crossroads', 'oxsts'))
    expect(await page.getByRole('alert').count()).toBe(0)
    expect((await ui.backend.openSession()).flavorId).toBe('oxsts-with-gamma-library')
    await expect.poll(async () => {
      return toolbar(page).library.innerText()
    }).toContain('Gamma library')
    await casesListed(page)
  })
})

describe('an address that names what Live does not have', () => {
  test('says a model of the fragment that cannot be read was not, and opens the example', async ({ ui }) => {
    const page = await ui.open('/language/modeling-and-verification#model=garbled')

    await expect.poll(async () => {
      return page.getByRole('alert').filter({ hasText: 'The model in the link could not be read' }).count()
    }).toBe(1)
    await expect.poll(async () => {
      return page.title()
    }).toBe(titleOf('oxsts', 'modeling-and-verification'))
  })

  test('opens a model of the fragment as a shared model', async ({ ui }) => {
    ui.backend.cases = []
    const model = await encodeCompressedBase64Url('package shared\n')
    const page = await ui.open(`/language#model=${model}`)

    await expect.poll(async () => {
      return page.title()
    }).toBe('Shared model - Semantifyr - Semantifyr Live')
    await expect.poll(async () => {
      return (await editor(page).lines.innerText()).replace(/\u00a0/g, ' ')
    }).toContain('package shared')
  })
})

describe('the history of a visit', () => {
  test('pushes a switch of example, language and flavour, and Back and Forward reopen each with its text', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/modeling-and-verification')
    await casesListed(page)

    await chooseExample(page, servedExample('oxsts', 'semantic-libraries').label)
    await expect.poll(async () => {
      return pathOf(page)
    }).toBe('/language/semantic-libraries')
    await toolbar(page).library.click()
    await page.getByRole('menuitem', { name: /Gamma's semantics/ }).click()
    await expect.poll(async () => {
      return pathOf(page)
    }).toBe('/language/level-crossing?library=gamma')
    await toolbar(page).language('Gamma').click()
    await expect.poll(async () => {
      return pathOf(page)
    }).toBe('/gamma/level-crossing')
    await casesListed(page)

    const visited: string[] = []
    for (const move of ['back', 'back', 'back', 'forward'] as const) {
      await (move === 'back' ? page.goBack() : page.goForward())
      await expect.poll(async () => {
        return page.title()
      }).toMatch(/ - Semantifyr Live$/)
      visited.push(`${pathOf(page)} ${await page.title()}`)
    }

    expect(visited).toEqual([
      `/language/level-crossing?library=gamma ${titleOf('gamma', 'level-crossing', 'oxsts')}`,
      `/language/semantic-libraries ${titleOf('oxsts', 'semantic-libraries')}`,
      `/language/modeling-and-verification ${titleOf('oxsts', 'modeling-and-verification')}`,
      `/language/semantic-libraries ${titleOf('oxsts', 'semantic-libraries')}`,
    ])
    await expect.poll(async () => {
      return editor(page).lines.innerText()
    }).toContain('library')
  })
})
