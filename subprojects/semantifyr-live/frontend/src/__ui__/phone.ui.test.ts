/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { CAN_LIGHT, NEVER_LIT } from './fake/defaults'
import { gate, Held } from './gate'
import { casesListed, results, servedExample, statesOf, test, titleOf } from './harness'
import { misfits, THEMES, type Theme } from './layout'

const PHONE = { width: 390, height: 844, touch: true }
const TABLET = { width: 1024, height: 768, touch: true }

function phone(page: Page) {
  return {
    shell: page.getByTestId('phone-shell'),
    tab: (label: string) => {
      return page.locator('.phone-bar .phone-tab', { hasText: label })
    },
    verify: page.locator('.phone-verify'),
    lines: page.locator('.view-lines').first(),
  }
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
    const page = await ui.open('/language/level-crossing?library=gamma', PHONE)
    await ready(page)
    expect(await phone(page).shell.getAttribute('data-pane')).toBe('model')

    await phone(page).verify.click()
    await phone(page).tab('Results').click()
    await expect.poll(async () => {
      return page.locator('.phone-case.status-failed').count()
    }).toBeGreaterThan(0)
    expect(await phone(page).shell.getAttribute('data-pane')).toBe('results')
    await expect.poll(async () => {
      return phone(page).tab('Trace').isEnabled()
    }).toBe(true)
    await phone(page).tab('Trace').click()

    await expect.poll(async () => {
      return page.locator('.case-trace').count()
    }).toBe(1)
    expect(await phone(page).shell.getAttribute('data-pane')).toBe('trace')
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
    await chooser.locator('.chooser-item', { hasText: servedExample('gamma', 'crossroads').label }).click()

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
    const page = await ui.open('/language/level-crossing?library=gamma', TABLET)
    await casesListed(page)
    await results(page).verifyAll.tap()
    await expect.poll(async () => {
      return page.locator('section.trace .case-trace').count()
    }).toBe(1)
    await page.locator('section.trace .trace-views button[data-view="witness"]').tap()
    const traceText = page.locator('section.trace .trace-editor textarea.inputarea')
    await expect.poll(async () => {
      return traceText.getAttribute('readonly')
    }).toBe('true')
    await page.locator('section.trace .frame-open').tap()
    const tabText = page.locator('section.editor.is-readonly textarea.inputarea')
    await expect.poll(async () => {
      return tabText.getAttribute('readonly')
    }).toBe('true')

    await page.locator('section.editor .view-lines').first().tap()
    await page.locator('section.trace .trace-editor .view-lines').tap()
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
      const shell = document.querySelector('[data-testid=phone-shell]')!.getBoundingClientRect()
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
      const rows = page.locator('.phone-case')
      const shown = async (selector: string, count = 1): Promise<void> => {
        await expect.poll(async () => {
          return page.locator(selector).count()
        }, { message: selector }).toBe(count)
      }
      await ready(page)

      await expectPhoneFits(page, theme)
      await phone(page).tab('Results').click()
      await shown('.phone-init-step.is-current', 2)
      await expectPhoneFits(page, theme)
      await phone(page).verify.click()
      await shown('.phone-init-pressed')
      await expectPhoneFits(page, theme)
      discovery.open()
      await shown('.phone-case.status-queued', 2)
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
      await shown('.phone-tab .tab-dot.status-failed')
      await expectPhoneFits(page, theme)
      await page.locator('.phone-case.status-failed').click()
      await expect.poll(async () => {
        return phone(page).shell.getAttribute('data-pane')
      }).toBe('trace')
      for (const [view, content] of [
        ['steps', '.pane-trace [data-testid=trace-steps] .step'],
        ['calls', '.pane-trace [data-testid=trace-calls], .pane-trace [data-testid=trace-no-calls]'],
        ['witness', '.pane-trace .trace-frame .trace-editor:not(.is-loading) .view-line'],
      ] as const) {
        await page.locator(`.pane-trace .trace-views [data-view=${view}]`).click()
        await expect.poll(async () => {
          return page.locator(content).count()
        }, { message: content, timeout: 30_000 }).toBeGreaterThan(0)
        await expect.poll(async () => {
          return phoneMisfits(page, theme, [
            '.trace-views .segmented-option',
          ])
        }, { message: `the ${view} view` }).toEqual([])
      }
      await page.getByRole('button', { name: 'Menu' }).click()
      await shown('.sheet-bottom')
      await expectPhoneFits(page, theme)
      await page.locator('.sheet-bottom .sheet-item', { hasText: /^Verification/ }).click()
      await shown('.portfolio-choice', 4)
      await expectPhoneFits(page, theme)
      await page.keyboard.press('Escape')
      await shown('.sheet-bottom', 0)
      await page.getByRole('button', { name: 'Choose a model' }).click()
      await shown('.sheet-full .chooser-item.is-current')
      await expectPhoneFits(page, theme)
    })
  }
})
