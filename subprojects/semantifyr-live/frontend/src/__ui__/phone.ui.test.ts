/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Locator, Page } from 'playwright'
import { describe, expect } from 'vitest'

import { CAN_LIGHT, LAMP_CASES, NEVER_LIT, PORTFOLIOS } from './fake/defaults'
import { gate, Held } from './gate'
import { casesListed, editor, results, servedExample, statesOf, test, titleOf } from './harness'
import { misfits, THEMES, type Theme } from './layout'

const PHONE = { width: 390, height: 844, touch: true }
const TABLET = { width: 1024, height: 768, touch: true }

function phone(page: Page) {
  const panes = page.getByRole('navigation', { name: 'Panes' })
  return {
    pane: panes.getByRole('button', { pressed: true }),
    tab: (label: string) => {
      return panes.getByRole('button', { name: label, exact: true })
    },
    verify: panes.getByRole('button', { name: /^(Verify|Cancel)/ }),
    lines: page.getByRole('region', { name: 'Model' }).or(page.getByRole('region', { name: 'Editor' })).locator('.view-lines').first(),
  }
}

function trace(page: Page) {
  return page.getByRole('region', { name: 'Trace' })
}

function traceViews(page: Page) {
  return trace(page).getByRole('group', { name: 'Views of the trace' })
}

function caseItems(page: Page) {
  return page.getByRole('list', { name: 'Verification cases' }).getByRole('listitem')
}

function openCase(page: Page, name: string) {
  return page.getByRole('list', { name: 'Verification cases' }).getByRole('button', { name: `Open ${name}`, exact: true }).click()
}

// Playwright cannot emulate any-pointer; a Samsung phone's pen digitizer reports a fine pointer among any
function penDigitizer(): void {
  const matchMedia = window.matchMedia.bind(window)
  window.matchMedia = (query) => {
    const list = matchMedia(query)
    if (query === '(any-pointer: fine)') {
      Object.defineProperty(list, 'matches', { value: true })
    }
    return list
  }
}

async function drawn(page: Page): Promise<void> {
  await page.evaluate(async () => {
    for (let frame = 0; frame < 2; frame++) {
      await new Promise((resolve) => {
        requestAnimationFrame(resolve)
      })
    }
  })
}

async function ready(page: Page): Promise<void> {
  await expect.poll(async () => {
    return phone(page).lines.innerText()
  }).toContain('class')
}

describe('the phone', () => {
  test('shows one pane at a time, the results and the trace of a run among them', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/level-crossing?library=gamma', PHONE)
    await ready(page)
    expect(await phone(page).pane.innerText()).toBe('Model')

    await phone(page).verify.click()
    await phone(page).tab('Results').click()
    await expect.poll(async () => {
      return statesOf(caseItems(page), 'status-')
    }).toContain('failed')
    expect(await phone(page).pane.innerText()).toBe('Results')
    await expect.poll(async () => {
      return phone(page).tab('Trace').isEnabled()
    }).toBe(true)
    await phone(page).tab('Trace').click()

    await expect.poll(async () => {
      return traceViews(page).count()
    }).toBe(1)
    expect(await phone(page).pane.innerText()).toBe('Trace')
    expect(await phone(page).lines.isVisible()).toBe(false)
  })

  test('opens the menu as a sheet, and a model is chosen from its chooser', async ({ ui }) => {
    const page = await ui.open('/language/modeling-and-verification', PHONE)
    await ready(page)

    await page.getByRole('button', { name: 'Menu' }).click()
    await expect.poll(async () => {
      return page.getByRole('dialog', { name: 'Menu' }).isVisible()
    }).toBe(true)
    await page.keyboard.press('Escape')
    await page.getByRole('button', { name: 'Choose a model' }).click()
    const chooser = page.getByRole('dialog', { name: 'Choose a model' })
    await chooser.getByRole('group', { name: 'Language' }).getByRole('button', { name: /Gamma/ }).click()
    await chooser.getByRole('button', { name: servedExample('gamma', 'crossroads').label }).click()

    await expect.poll(async () => {
      return page.title()
    }).toBe(titleOf('gamma', 'crossroads'))
  })
})

describe('touch input', () => {
  for (const [shell, viewport] of [
    ['phone', PHONE],
    ['phone with a pen', { ...PHONE, before: penDigitizer }],
    ['tablet', TABLET],
  ] as const) {
    test(`locks the model of the ${shell} until Edit is pressed, and again when Done`, async ({ ui }) => {
      const page = await ui.open('/language/modeling-and-verification', viewport)
      await ready(page)

      await phone(page).lines.tap()
      await page.keyboard.insertText('locked ')
      await drawn(page)
      expect(await phone(page).lines.innerText()).not.toContain('locked')
      await page.getByRole('button', { name: 'Edit' }).first().tap()
      await phone(page).lines.tap()
      await page.keyboard.insertText('unlocked ')

      await expect.poll(async () => {
        return phone(page).lines.innerText()
      }).toContain('unlocked')
      await page.getByRole('button', { name: 'Done' }).first().tap()
      await page.keyboard.insertText('again ')
      await drawn(page)
      expect(await phone(page).lines.innerText()).not.toContain('again')
    })
  }

  test('keeps the on-screen keyboard closed over read-only documents, tapped or not, until a mouse shows itself', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/level-crossing?library=gamma', TABLET)
    await casesListed(page)
    await results(page).verifyAll.tap()
    await expect.poll(async () => {
      return traceViews(page).count()
    }).toBe(1)
    await traceViews(page).getByRole('button', { name: 'Witness', exact: true }).tap()
    const traceText = trace(page).getByRole('region', { name: 'Trace text' }).locator('textarea.inputarea')
    await expect.poll(async () => {
      return traceText.getAttribute('readonly')
    }).toBe('true')
    await trace(page).getByRole('button', { name: 'Open', exact: true }).tap()
    const tabText = editor(page).area.locator('textarea.inputarea')
    await expect.poll(async () => {
      return tabText.getAttribute('readonly')
    }).toBe('true')

    await editor(page).lines.tap()
    await trace(page).getByRole('region', { name: 'Trace text' }).locator('.view-lines').tap()
    expect([await traceText.getAttribute('readonly'), await tabText.getAttribute('readonly')], 'a tap sends compatibility mouse moves').toEqual(['true', 'true'])

    await page.mouse.move(200, 200)

    await expect.poll(async () => {
      return [await traceText.getAttribute('readonly'), await tabText.getAttribute('readonly')]
    }).toEqual([null, null])
  })
})

// the phone fills the viewport with one pane, its bar inside it, and the views of a trace and the lines of each editor fit its width
async function phoneMisfits(page: Page, theme: Theme, inView: readonly string[] = []): Promise<string[]> {
  const found = await misfits(page, theme, {
    surfaces: [
      'body',
      '.monaco-editor',
    ],
    inView: [
      '.phone-bottom',
      ...inView,
    ],
    whole: [
      '.phone-bar',
      '.pane-header .counts',
      '.phone-case',
      '.phone-case-outcome',
      '.sheet-item',
      '.chooser-languages',
      '.phone-init-step',
      '.trace-views',
    ],
  })
  return [
    ...found,
    ...await page.evaluate(() => {
      const shellFound: string[] = []
      const shell = document.querySelector('.phone')!.getBoundingClientRect()
      if (Math.round(shell.width) !== window.innerWidth || Math.round(shell.height) !== window.innerHeight) {
        shellFound.push(`the phone is ${shell.width} by ${shell.height} in ${window.innerWidth} by ${window.innerHeight}`)
      }
      const shown = [...document.querySelectorAll<HTMLElement>('.phone .pane')].filter((pane) => {
        return !pane.hidden
      })
      if (shown.length !== 1) {
        shellFound.push(`${shown.length} panes shown`)
      }
      for (const editor of shown[0]?.querySelectorAll('.monaco-editor') ?? []) {
        const lines = editor.querySelector('.view-lines')
        if (lines !== null && lines.scrollWidth > editor.clientWidth) {
          shellFound.push(`an editor's lines run ${lines.scrollWidth} px in ${editor.clientWidth} px`)
        }
      }
      return shellFound
    }),
  ]
}

async function expectPhoneFits(page: Page, theme: Theme): Promise<void> {
  expect(await phoneMisfits(page, theme)).toEqual([])
}

describe('the phone\'s layout', () => {
  for (const theme of THEMES) {
    test(`lays out each pane through a run, its trace's views, the menu and the chooser in the ${theme} theme`, async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const discovery = gate()
      const diagnostics = gate()
      const queue = new Held()
      const verification = new Held()
      ui.backend.answer('discover', async (_request, stated) => {
        await discovery.passed
        return stated()
      })
      ui.backend.answer('diagnostics', async (_request, stated) => {
        await diagnostics.passed
        return stated()
      })
      ui.backend.answer('queue', queue.wait)
      ui.backend.answer('verify', verification.verify)
      const page = await ui.open('/language/level-crossing?library=gamma', { ...PHONE, colorScheme: theme })
      const rows = caseItems(page)
      const shown = async (target: string | Locator, count = 1): Promise<void> => {
        const locator = typeof target === 'string' ? page.locator(target) : target
        await expect.poll(async () => {
          return locator.count()
        }, { message: String(target) }).toBe(count)
      }
      await ready(page)

      await expectPhoneFits(page, theme)
      await phone(page).tab('Results').click()
      await shown(page.getByRole('region', { name: 'Results' }).getByRole('listitem').and(page.locator('[aria-current="step"]')), 2)
      await expectPhoneFits(page, theme)
      await phone(page).verify.click()
      await shown('.phone-init-pressed')
      await expectPhoneFits(page, theme)
      discovery.open()
      await expect.poll(async () => {
        return statesOf(rows, 'status-')
      }).toEqual(['queued', 'queued'])
      await expectPhoneFits(page, theme)
      diagnostics.open()
      await expect.poll(() => {
        return queue.started.length
      }).toBe(2)
      queue.open(NEVER_LIT)
      await expect.poll(async () => {
        return statesOf(rows, 'status-')
      }).toEqual(['running', 'queued'])
      await expectPhoneFits(page, theme)
      queue.open(CAN_LIGHT)
      ui.backend.answer('queue', () => {})
      verification.open(NEVER_LIT, CAN_LIGHT)
      await expect.poll(async () => {
        return statesOf(rows, 'status-')
      }).toEqual(['failed', 'passed'])
      await shown(phone(page).tab('Results').locator('.status-failed'))
      await expectPhoneFits(page, theme)
      await openCase(page, NEVER_LIT)
      await expect.poll(async () => {
        return phone(page).pane.innerText()
      }).toBe('Trace')
      for (const [view, content] of [
        ['Steps', trace(page).getByRole('list', { name: 'Steps' }).getByRole('listitem')],
        ['Calls', trace(page).getByRole('region', { name: 'Calls' }).or(trace(page).getByRole('note'))],
        ['Witness', trace(page).getByRole('region', { name: 'Trace text' }).locator('.view-line')],
      ] as const) {
        await traceViews(page).getByRole('button', { name: view, exact: true }).click()
        await expect.poll(async () => {
          return content.count()
        }, { message: view, timeout: 30_000 }).toBeGreaterThan(0)
        await expect.poll(async () => {
          return phoneMisfits(page, theme, [
            '.trace-views .segmented-option',
          ])
        }, { message: `the ${view} view` }).toEqual([])
      }
      await page.getByRole('button', { name: 'Menu' }).click()
      const menu = page.getByRole('dialog', { name: 'Menu' })
      await shown(menu)
      await expectPhoneFits(page, theme)
      await menu.getByRole('button', { name: /^Verification/ }).click()
      await shown(page.getByRole('menuitemradio'), PORTFOLIOS.portfolios.filter((portfolio) => {
        return portfolio.available
      }).length)
      await expectPhoneFits(page, theme)
      await page.keyboard.press('Escape')
      await shown(page.getByRole('dialog'), 0)
      await page.getByRole('button', { name: 'Choose a model' }).click()
      await shown(page.getByRole('dialog', { name: 'Choose a model' }).locator('[aria-current="true"]'))
      await expectPhoneFits(page, theme)
    })
  }
})
