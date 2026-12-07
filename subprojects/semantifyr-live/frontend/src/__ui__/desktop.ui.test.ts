/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Locator, Page } from 'playwright'
import { describe, expect } from 'vitest'

import { editorKeysOf } from '../__browser__/testBrowser'
import { CAN_LIGHT, failing, LAMP, LAMP_CASES, NEVER_LIT, reportFor, statedCase, validWitness } from './fake/defaults'
import { gate, CaseGates } from './gate'
import { casesListed, editor, results, sharedLink, statesOf, test, toolbar } from './harness'
import { expectFits, THEMES, type Bounds } from './layout'

const LEVEL_CROSSING = '/language/level-crossing?library=gamma'

const WHOLE = [
  '.toolbar-group',
  '.language-switch',
  '.results-header',
  '.counts',
  '.case-row',
  '.case-outcome',
  '.status-message',
  '.status-end',
  '.initialization-step',
]

const SURFACES = [
  'body',
  '.monaco-editor',
]

const DESKTOP: Bounds = {
  opaqueSurfaces: SURFACES,
  insideViewport: [
    '.toolbar .button, .toolbar .segmented-option',
    '.results-header .button-primary, .results-header .button-cancel',
  ],
  uncut: WHOLE,
}

const WAITING: Bounds = {
  insideViewport: [
    '.results-header .button-primary',
  ],
  uncut: WHOLE,
}

async function shown(page: Page, target: string | Locator, count = 1): Promise<void> {
  const locator = typeof target === 'string' ? page.locator(target) : target
  await expect.poll(async () => {
    return locator.count()
  }, { message: String(target), timeout: 60_000 }).toBe(count)
}

async function rowStates(page: Page): Promise<string[]> {
  return statesOf(results(page).rows, 'status-')
}

for (const theme of THEMES) {
  describe(`the desktop shell in the ${theme} theme`, () => {
    test('lays out a run, from the language server starting to the results an edit makes outdated', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const discovery = gate()
      const diagnostics = gate()
      const queue = new CaseGates()
      const verification = new CaseGates()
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
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })

      await shown(page, results(page).initialization.locator('[aria-current="step"]'), 2)
      await expectFits(page, theme, DESKTOP)
      await results(page).verifyAll.click()
      await shown(page, '.initialization-pressed')
      await expectFits(page, theme, DESKTOP)
      discovery.open()
      await expect.poll(async () => {
        return rowStates(page)
      }).toEqual(['queued', 'queued'])
      await shown(page, '.connection.is-busy')
      await expectFits(page, theme, DESKTOP)
      diagnostics.open()
      await expect.poll(() => {
        return queue.started.length
      }).toBe(2)
      expect(await rowStates(page)).toEqual(['queued', 'queued'])
      await expectFits(page, theme, DESKTOP)
      queue.open(NEVER_LIT)
      await expect.poll(async () => {
        return rowStates(page)
      }).toEqual(['running', 'queued'])
      await expectFits(page, theme, DESKTOP)
      queue.open(CAN_LIGHT)
      ui.backend.answer('queue', () => {})
      verification.open(NEVER_LIT, CAN_LIGHT)
      await expect.poll(async () => {
        return rowStates(page)
      }).toEqual(['failed', 'passed'])
      await shown(page, results(page).trace.getByRole('group', { name: 'Views of the trace' }))
      await expectFits(page, theme, DESKTOP)
      ui.backend.answer('verify', new CaseGates().verify)
      await results(page).verifyAll.click()
      await shown(page, results(page).rows.getByRole('button', { name: /^Cancel / }), 2)
      await expectFits(page, theme, DESKTOP)
      await results(page).cancel.click()
      await expect.poll(async () => {
        return rowStates(page)
      }).toEqual(['failed', 'passed'])
      await editor(page).lines.click()
      await page.keyboard.press((await editorKeysOf(page)).endOfDocument)
      await page.keyboard.type('\n')

      await shown(page, results(page).rows.and(page.locator('.is-outdated')), 2)
      expect(await page.locator('.case-row.is-outdated .verdict-word').evaluateAll((words: Element[]) => {
        return words.map((word) => {
          return getComputedStyle(word).opacity
        })
      }), 'the verdict of an outdated result in full').toEqual(['1', '1'])
      await expectFits(page, theme, DESKTOP)
    })

    test('lays out the model of the address while the server does not answer', async ({ ui }) => {
      ui.backend.rest('GET /api/flavors', () => {
        return 'unreachable'
      })
      const page = await ui.open('/gamma/crossroads', { colorScheme: theme })

      await shown(page, '.initialization-step.is-failed')
      await expect.poll(async () => {
        return editor(page).area.locator('[data-language]').getAttribute('data-language')
      }).toBe('gamma')
      await expectFits(page, theme, WAITING)
    })

    test('lays out a session the server refuses while it retries', async ({ ui }) => {
      ui.backend.connect = () => {
        return { code: 4429, reason: 'Too many sessions' }
      }
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })

      await shown(page, '.connection .connection-reason')
      await shown(page, '.initialization-note')
      await expectFits(page, theme, WAITING)
    })

    test('lays out a session the server ended, with its Reconnect', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)

      ui.backend.session().close(4000, 'Session terminated by an administrator')

      await shown(page, results(page).status.getByRole('button'))
      await expectFits(page, theme, DESKTOP)
    })

    test('lays out a connection lost in a run, its cases cancelled while it reconnects', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const verification = new CaseGates()
      ui.backend.answer('verify', verification.verify)
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)
      await results(page).verifyAll.click()
      await expect.poll(() => {
        return verification.started.length
      }).toBe(2)
      ui.backend.connect = () => {
        return 'silent'
      }

      ui.backend.session().close(1011, 'Internal error')

      await shown(page, results(page).status.getByRole('button'))
      await shown(page, '.case-row .case-message', 2)
      await expectFits(page, theme, DESKTOP)
    })

    test('lays out a language server that does not end its start, and a discovery that does not answer', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      ui.backend.answer('diagnostics', () => {
        return new Promise(() => {})
      })
      const starting = await ui.open(LEVEL_CROSSING, { fakeClock: true, colorScheme: theme })
      await casesListed(starting)

      await starting.clock.fastForward('01:01')

      await shown(starting, '.status-message.is-problem')
      await expectFits(starting, theme, DESKTOP)
      ui.backend.answer('discover', () => {
        return new Promise(() => {})
      })
      const finding = await ui.open(LEVEL_CROSSING, { fakeClock: true, colorScheme: theme })
      await shown(finding, results(finding).initialization.locator('[aria-current="step"]'), 2)

      await finding.clock.fastForward('00:31')

      await shown(finding, '.initialization-step.is-failed')
      await shown(finding, '.initialization-note')
      await expectFits(finding, theme, WAITING)
    })

    test('lays out each language, a flavour with a problem, a model without cases and an address it does not have', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      ui.backend.compiled = { status: 'compiled', oxsts: LAMP, message: null }
      const gamma = await ui.open('/gamma/level-crossing', { colorScheme: theme })
      await casesListed(gamma)
      await shown(gamma, '.tab-model .language-mark[data-language=gamma]')
      await expectFits(gamma, theme, DESKTOP)
      await results(gamma).column.getByRole('button', { name: 'Open the Semantifyr model the model compiles to' }).click()
      await shown(gamma, editor(gamma).tabs.nth(1).and(editor(gamma).selectedTab))
      await expectFits(gamma, theme, DESKTOP)
      await gamma.close()

      const plain = await ui.open('/language/level-crossing', { colorScheme: theme })
      await casesListed(plain)
      await shown(plain, '.tab-model .language-mark[data-language=oxsts]')
      await shown(plain, '.flavour-button')
      await expectFits(plain, theme, DESKTOP)
      await plain.close()

      ui.backend.answer('diagnostics', () => {
        return [
          {
            range: { start: { line: 0, character: 0 }, end: { line: 0, character: 7 } },
            severity: 1,
            message: 'Something is wrong',
            source: 'semantifyr',
          },
        ]
      })
      const broken = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(broken)
      await shown(broken, '.problem-counts.has-problems')
      await expectFits(broken, theme, DESKTOP)
      await broken.close()

      ui.backend.answers = {}
      ui.backend.cases = []
      const empty = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await shown(empty, '.results .initialization', 0)
      await shown(empty, 'section.trace .empty-hint')
      await expectFits(empty, theme, DESKTOP)
      await empty.close()

      const unknown = await ui.open('/language/level-crosing', { colorScheme: theme })
      await shown(unknown, '.orientation.is-error')
      await shown(unknown, 'section.editor .monaco-editor')
      await expectFits(unknown, theme, DESKTOP)
    })

    test('lays out its menus, popovers and dialogs inside the viewport', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      ui.backend.answer('diagnostics', () => {
        return [
          {
            range: { start: { line: 0, character: 0 }, end: { line: 0, character: 7 } },
            severity: 1,
            message: 'Something is wrong',
            source: 'semantifyr',
          },
          {
            range: { start: { line: 2, character: 0 }, end: { line: 2, character: 5 } },
            severity: 2,
            message: 'Something is odd',
            source: 'semantifyr',
          },
        ]
      })
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)
      const opened = async (open: () => Promise<void>, popup: string): Promise<void> => {
        await open()
        await shown(page, popup)
        await expectFits(page, theme, {
          opaqueSurfaces: SURFACES,
          insideViewport: [
            popup,
          ],
          uncut: WHOLE,
        })
        await page.keyboard.press('Escape')
        await shown(page, popup, 0)
      }

      await toolbar(page).example.focus()
      await page.keyboard.press('Enter')
      await expect.poll(async () => {
        return page.getByRole('menu').getByRole('menuitem').count()
      }).toBeGreaterThan(2)
      await page.keyboard.press('ArrowDown')
      await shown(page, '[role=menu] [role=menuitem][data-highlighted]')
      expect(await page.getByRole('menu').getByRole('menuitem').evaluateAll((items: Element[]) => {
        return items.filter((item) => {
          return item.getAttribute('aria-current') !== 'true'
        }).map((item) => {
          return `${item.hasAttribute('data-highlighted')} ${getComputedStyle(item).boxShadow.includes('inset')}`
        })
      }), 'a bar beside the highlighted entry alone').toEqual(expect.arrayContaining(['true true', 'false false']))
      await expectFits(page, theme, {
        opaqueSurfaces: SURFACES,
        insideViewport: [
          '[role=menu]',
        ],
        uncut: WHOLE,
      })
      await page.keyboard.press('Escape')
      await opened(async () => {
        await toolbar(page).bar.getByRole('button', { name: 'About' }).click()
      }, '.dialog')
      await opened(async () => {
        await page.getByRole('button', { name: 'Portfolios and validation' }).click()
      }, '.settings-popover')
      await opened(async () => {
        await page.getByRole('button', { name: /^Problems in the model: / }).click()
      }, '.problems-popover')
      await opened(async () => {
        await toolbar(page).bar.getByRole('button', { name: 'Share' }).click()
      }, '.share-popover')
      const saveOptions = page.getByRole('button', { name: 'Save options' })
      const width = (await saveOptions.boundingBox())?.width
      await opened(async () => {
        await saveOptions.click()
        expect((await saveOptions.boundingBox())?.width, 'the save options keep their width').toBe(width)
      }, '.save-menu')
    })

    test('lays out a case the server finds inconclusive, and a validation while the server runs it', async ({ ui }) => {
      const [neverLit, canLight] = LAMP_CASES
      ui.backend.cases = [
        statedCase(neverLit!.id, neverLit!.line, reportFor(neverLit!.id, { verdict: 'Inconclusive', backendId: 'theta', seconds: 2.9 }), validWitness(neverLit!.id)),
        canLight!,
      ]
      const validation = new CaseGates()
      ui.backend.answer('validate', async (request, stated) => {
        await validation.wait(request)
        return stated()
      })
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)

      await results(page).verifyAll.click()

      await expect.poll(async () => {
        return rowStates(page)
      }).toEqual(['inconclusive', 'passed'])
      await shown(page, '.case-row .validation-mark.is-validating')
      await expectFits(page, theme, DESKTOP)
      await results(page).row(NEVER_LIT).click()
      await shown(page, results(page).trace.locator('.empty-hint'))
      await expectFits(page, theme, DESKTOP)
      validation.open(CAN_LIGHT)
    })

    test('lays out the results collapsed to a rail', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)

      await page.getByRole('button', { name: 'Collapse the panel' }).click()

      await shown(page, '.rail')
      await shown(page, '.results', 0)
      await expectFits(page, theme, {
        opaqueSurfaces: SURFACES,
        insideViewport: [
          '.rail .rail-verify',
        ],
        uncut: WHOLE,
      })
    })

    test('lays out unsaved edits and a file dragged over the editor', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)
      await editor(page).lines.click()
      await page.keyboard.press((await editorKeysOf(page)).endOfDocument)
      await page.keyboard.type('\n')

      await shown(page, editor(page).tabs.first().getByRole('img', { name: 'Unsaved changes' }))
      await expectFits(page, theme, DESKTOP)
      await page.evaluate(() => {
        const files = new DataTransfer()
        files.items.add(new File(['package dropped\n'], 'dropped.semantifyr'))
        document.querySelector('section.editor')?.dispatchEvent(new DragEvent('dragenter', { dataTransfer: files, bubbles: true, cancelable: true }))
      })
      await shown(page, page.getByText('Drop to open the file'))
      await expectFits(page, theme, {
        opaqueSurfaces: SURFACES,
        insideViewport: [
          '.drop-target',
        ],
        uncut: WHOLE,
      })
    })

    test('lays out the verdicts of a share link while its own run waits, and where its own run differs', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const sharer = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(sharer)
      await results(sharer).verifyAll.click()
      await expect.poll(async () => {
        return rowStates(sharer)
      }).toEqual(['failed', 'passed'])
      const link = await sharedLink(sharer)
      const address = `${link.pathname}${link.search}${link.hash}`
      await sharer.close()
      const verification = new CaseGates()
      ui.backend.answer('verify', verification.verify)

      const waiting = await ui.open(address, { colorScheme: theme })
      await shown(waiting, results(waiting).rows.locator('.shared-tag'), 2)
      await shown(waiting, results(waiting).column.getByRole('note'))
      await expectFits(waiting, theme, DESKTOP)
      await waiting.close()
      verification.open(NEVER_LIT, CAN_LIGHT)
      ui.backend.answers = {}
      const [neverLit, canLight] = LAMP_CASES
      ui.backend.cases = [
        neverLit!,
        failing(canLight!.id, canLight!.line),
      ]

      const differing = await ui.open(address, { colorScheme: theme })
      await shown(differing, '.case-row .differs-tag')
      await shown(differing, results(differing).column.getByRole('note'))
      await expectFits(differing, theme, DESKTOP)
    })
  })
}

for (const theme of THEMES) {
  describe(`the desktop shell on a tablet in the ${theme} theme`, () => {
    for (const [orientation, width, height] of [
      ['portrait', 768, 1024],
      ['landscape', 1024, 768],
    ] as const) {
      test(`lays out the widest toolbar, the results and a long file name in ${orientation}`, async ({ ui }) => {
        ui.backend.cases = LAMP_CASES
        const tablet: Bounds = {
          opaqueSurfaces: SURFACES,
          insideViewport: [
            '.toolbar .button, .toolbar .segmented-option',
            '.results-header .button',
            '.statusbar',
          ],
          uncut: WHOLE,
        }
        const page = await ui.open('/language/extending-the-library', { width, height, colorScheme: theme })
        await casesListed(page)
        const toolbarMisfits = async (): Promise<string[]> => {
          return page.evaluate(() => {
            const found: string[] = []
            const button = document.querySelector('.toolbar-group .example-button')!.getBoundingClientRect()
            const label = document.querySelector('.example-label')!
            if (button.right > document.querySelector('.toolbar-group-end')!.getBoundingClientRect().left) {
              found.push('the example button runs into the end of the toolbar')
            }
            if (button.width < 64) {
              found.push(`the example button is ${button.width} px wide`)
            }
            if (label.getBoundingClientRect().right > button.right) {
              found.push('the example name runs past its button')
            }
            if (label.scrollWidth > label.clientWidth && getComputedStyle(label).textOverflow !== 'ellipsis') {
              found.push('the cut example name ends in no ellipsis')
            }
            return found
          })
        }

        await expectFits(page, theme, tablet)
        expect(await toolbarMisfits()).toEqual([])
        await results(page).verifyAll.click()
        await expect.poll(async () => {
          return rowStates(page)
        }).toEqual(['failed', 'passed'])
        await expectFits(page, theme, tablet)
        const name = 'level-crossing-with-a-third-track-and-a-second-barrier.semantifyr'
        await page.evaluate((fileName) => {
          const files = new DataTransfer()
          files.items.add(new File(['package dropped\n'], fileName))
          const target = document.querySelector('section.editor') ?? document.body
          for (const type of [
            'dragenter',
            'dragover',
            'drop',
          ]) {
            target.dispatchEvent(new DragEvent(type, { dataTransfer: files, bubbles: true, cancelable: true }))
          }
        }, name)
        await expect.poll(async () => {
          return toolbar(page).example.innerText()
        }).toBe(name)
        expect(await toolbar(page).example.getByText(name, { exact: true }).evaluate((label) => {
          return label.scrollWidth > label.clientWidth
        }), 'the name is cut').toBe(true)
        await expectFits(page, theme, tablet)
        expect(await toolbarMisfits()).toEqual([])
      })
    }
  })
}
