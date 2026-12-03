/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { editorKeysOf } from '../__browser__/testBrowser'
import { CAN_LIGHT, failing, LAMP_CASES, NEVER_LIT, reportFor, statedCase } from './fake/defaults'
import { gate, Held } from './gate'
import { casesListed, editor, results, statesOf, test } from './harness'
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
  surfaces: SURFACES,
  inView: [
    '.toolbar .button, .toolbar .segmented-option',
    '.results-header .button-primary, .results-header .button-cancel',
  ],
  whole: WHOLE,
}

const WAITING: Bounds = {
  inView: [
    '.results-header .button-primary',
  ],
  whole: WHOLE,
}

async function shown(page: Page, selector: string, count = 1): Promise<void> {
  await expect.poll(async () => {
    return page.locator(selector).count()
  }, { message: selector, timeout: 60_000 }).toBe(count)
}

async function rowStates(page: Page): Promise<string[]> {
  return statesOf(results(page).rows, 'status-')
}

for (const theme of THEMES) {
  describe(`the desktop shell in the ${theme} theme`, () => {
    test('lays out a run, from the language server starting to the results an edit makes outdated', async ({ ui }) => {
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
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })

      await shown(page, '.results .initialization-step.is-current', 2)
      await expectFits(page, theme, DESKTOP)
      await results(page).verifyAll.click()
      await shown(page, '.initialization-pressed')
      await expectFits(page, theme, DESKTOP)
      discovery.open()
      await shown(page, '.case-row.status-queued', 2)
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
      await shown(page, 'section.trace .case-trace')
      await expectFits(page, theme, DESKTOP)
      ui.backend.answer('verify', new Held().verify)
      await results(page).verifyAll.click()
      await shown(page, '.case-row .rerun-tag', 2)
      await expectFits(page, theme, DESKTOP)
      await results(page).cancel.click()
      await expect.poll(async () => {
        return rowStates(page)
      }).toEqual(['failed', 'passed'])
      await editor(page).lines.click()
      await page.keyboard.press((await editorKeysOf(page)).endOfDocument)
      await page.keyboard.type('\n')

      await shown(page, '.case-row.is-outdated .outdated-tag', 2)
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
        return page.getByTestId('waiting-model').getAttribute('data-language')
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
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)

      ui.backend.session().close(4000, 'Session terminated by an administrator')

      await shown(page, '[data-testid=status-message] .button-link')
      await expectFits(page, theme, DESKTOP)
    })

    test('lays out a connection lost in a run, its cases cancelled while it reconnects', async ({ ui }) => {
      const verification = new Held()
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

      await shown(page, '[data-testid=status-message] .button-link')
      await shown(page, '.case-row .case-message', 2)
      await expectFits(page, theme, DESKTOP)
    })

    test('lays out a language server that does not end its start, and a discovery that does not answer', async ({ ui }) => {
      ui.backend.answer('diagnostics', () => {
        return new Promise(() => {})
      })
      const starting = await ui.open(LEVEL_CROSSING, { clock: true, colorScheme: theme })
      await casesListed(starting)

      await starting.clock.fastForward('01:01')

      await shown(starting, '.status-message.is-problem')
      await expectFits(starting, theme, DESKTOP)
      ui.backend.answer('discover', () => {
        return new Promise(() => {})
      })
      const finding = await ui.open(LEVEL_CROSSING, { clock: true, colorScheme: theme })
      await shown(finding, '.results .initialization-step.is-current', 2)

      await finding.clock.fastForward('00:31')

      await shown(finding, '.initialization-step.is-failed')
      await shown(finding, '.initialization-note')
      await expectFits(finding, theme, WAITING)
    })

    test('lays out each language, a flavour with a problem, a model without cases and an address it does not have', async ({ ui }) => {
      const gamma = await ui.open('/gamma/level-crossing', { colorScheme: theme })
      await casesListed(gamma)
      await shown(gamma, '.tab-model .language-mark[data-language=gamma]')
      await expectFits(gamma, theme, DESKTOP)
      await gamma.locator('.results-header .model-oxsts-button').click()
      await shown(gamma, '.tab.is-readonly[aria-selected=true]')
      await shown(gamma, '.readonly-banner')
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
          surfaces: SURFACES,
          inView: [
            popup,
          ],
          whole: WHOLE,
        })
        await page.keyboard.press('Escape')
        await shown(page, popup, 0)
      }

      await page.locator('.example-button').focus()
      await page.keyboard.press('Enter')
      await expect.poll(async () => {
        return page.locator('[role=menu] [role=menuitem]').count()
      }).toBeGreaterThan(2)
      await page.keyboard.press('ArrowDown')
      await shown(page, '[role=menu] [role=menuitem][data-highlighted]')
      expect(await page.locator('[role=menu] [role=menuitem]:not(.is-current)').evaluateAll((items: Element[]) => {
        return items.map((item) => {
          return `${item.hasAttribute('data-highlighted')} ${getComputedStyle(item).boxShadow.includes('inset')}`
        })
      }), 'a bar beside the highlighted entry alone').toEqual(expect.arrayContaining(['true true', 'false false']))
      await expectFits(page, theme, {
        surfaces: SURFACES,
        inView: [
          '[role=menu]',
        ],
        whole: WHOLE,
      })
      await page.keyboard.press('Escape')
      await opened(async () => {
        await page.locator('.toolbar').getByRole('button', { name: 'About' }).click()
      }, '.dialog')
      await opened(async () => {
        await page.getByRole('button', { name: 'Portfolios and validation' }).click()
      }, '.settings-popover')
      await opened(async () => {
        await page.locator('.problem-counts').click()
      }, '.problems-popover')
      await opened(async () => {
        await page.locator('.toolbar').getByRole('button', { name: 'Share' }).click()
      }, '.share-popover')
      const saveOptions = page.locator('.save-split button[aria-label="Save options"]')
      const width = (await saveOptions.boundingBox())?.width
      await opened(async () => {
        await saveOptions.click()
        expect((await saveOptions.boundingBox())?.width, 'the save options keep their width').toBe(width)
      }, '.save-menu')
    })

    test('lays out a case the server finds inconclusive, and a validation while the server runs it', async ({ ui }) => {
      const [neverLit, canLight] = LAMP_CASES
      ui.backend.cases = [
        statedCase(neverLit!.id, neverLit!.line, reportFor(neverLit!.id, { verdict: 'Inconclusive', backendId: 'theta', seconds: 2.9 })),
        canLight!,
      ]
      const validation = new Held()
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
      await shown(page, 'section.trace .empty-hint')
      await expectFits(page, theme, DESKTOP)
      validation.open(CAN_LIGHT)
    })

    test('lays out the results collapsed to a rail', async ({ ui }) => {
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)

      await page.getByRole('button', { name: 'Collapse the panel' }).click()

      await shown(page, '.rail')
      await shown(page, '.results', 0)
      await expectFits(page, theme, {
        surfaces: SURFACES,
        inView: [
          '.rail .rail-verify',
        ],
        whole: WHOLE,
      })
    })

    test('lays out unsaved edits and a file dragged over the editor', async ({ ui }) => {
      const page = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(page)
      await editor(page).lines.click()
      await page.keyboard.press((await editorKeysOf(page)).endOfDocument)
      await page.keyboard.type('\n')

      await shown(page, '.tab-model .unsaved-mark')
      await expectFits(page, theme, DESKTOP)
      await page.evaluate(() => {
        const files = new DataTransfer()
        files.items.add(new File(['package dropped\n'], 'dropped.semantifyr'))
        document.querySelector('section.editor')?.dispatchEvent(new DragEvent('dragenter', { dataTransfer: files, bubbles: true, cancelable: true }))
      })
      await shown(page, '[data-testid=drop-target]')
      await expectFits(page, theme, {
        surfaces: SURFACES,
        inView: [
          '[data-testid=drop-target]',
        ],
        whole: WHOLE,
      })
    })

    test('lays out the verdicts of a share link while its own run waits, and where its own run differs', async ({ ui }) => {
      const sharer = await ui.open(LEVEL_CROSSING, { colorScheme: theme })
      await casesListed(sharer)
      await results(sharer).verifyAll.click()
      await expect.poll(async () => {
        return rowStates(sharer)
      }).toEqual(['failed', 'passed'])
      await sharer.locator('.toolbar').getByRole('button', { name: 'Share' }).click()
      const link = new URL(await sharer.locator('.share-popover .field .mono').innerText())
      const address = `${link.pathname}${link.search}${link.hash}`
      await sharer.close()
      const verification = new Held()
      ui.backend.answer('verify', verification.verify)

      const waiting = await ui.open(address, { colorScheme: theme })
      await shown(waiting, '.case-row.is-shared .shared-tag', 2)
      await shown(waiting, '[data-testid=shared-notice]')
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
      await shown(differing, '[data-testid=shared-notice]')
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
        const tablet: Bounds = {
          surfaces: SURFACES,
          inView: [
            '.toolbar .button, .toolbar .segmented-option',
            '.results-header .button',
            '.statusbar',
          ],
          whole: WHOLE,
        }
        const page = await ui.open('/language/extending-the-library', { width, height, colorScheme: theme })
        await casesListed(page)
        const toolbar = async (): Promise<string[]> => {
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
        expect(await toolbar()).toEqual([])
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
          return page.locator('.example-label').innerText()
        }).toBe(name)
        expect(await page.locator('.example-label').evaluate((label) => {
          return label.scrollWidth > label.clientWidth
        }), 'the name is cut').toBe(true)
        await expectFits(page, theme, tablet)
        expect(await toolbar()).toEqual([])
      })
    }
  })
}
