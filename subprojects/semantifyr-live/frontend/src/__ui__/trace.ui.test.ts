/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { ReportCall, ReportTrace } from '@semantifyr/editor-common'
import type { Locator, Page } from 'playwright'
import { describe, expect } from 'vitest'

import sysmlExamples from '../../../../frontends/sysml/models/examples/manifest.json'
import { DOCUMENTS } from '../texts'
import { BUILTIN_LIBRARY_URI, CAN_LIGHT, failing, LAMP, LAMP_CASES, lineOf, NEVER_LIT, passing, reportFor, statedCase, validWitness, type StatedCase } from './fake/defaults'
import { casesListed, editor, results, servedExample, statesOf, test, type Ui } from './harness'
import { expectFits, THEMES, type Bounds, type Theme } from './layout'

function withGammaTrace(stated: StatedCase): StatedCase {
  if (stated.result.witnessUri === null) {
    return stated
  }
  const traceUri = stated.result.witnessUri.replace(/witness\.semantifyr$/, 'trace.get')
  const name = stated.id.split('::').at(-1) ?? stated.id
  const trace = `package lamp

trace ${name}Trace of ${name} {
    step {
        assert {
            state lamp.Main.Lit
        }
    }
}
`
  return { ...stated, result: { ...stated.result, traceUri }, documents: { ...stated.documents, [traceUri]: trace } }
}

const GAMMA_CASES = LAMP_CASES.map(withGammaTrace)

// named as the Semantifyr model the served SysML level crossing maps to names its cases
const SYSML_CASES = sysmlExamples.models.find((model) => {
  return model.file === servedExample('sysml', 'level-crossing').file
})!.cases.map((manifestCase, index) => {
  const id = `semantifyr::sysml::model::${manifestCase.name}`
  return manifestCase.verdict === 'Failed' ? failing(id, index) : passing(id, index)
})

function viewContent(trace: Locator, view: string): Locator {
  if (view === 'Steps') {
    return trace.getByRole('list', { name: 'Steps' })
  }
  if (view === 'Calls') {
    return trace.getByRole('region', { name: 'Calls' }).or(trace.getByRole('note'))
  }
  return trace.getByRole('region', { name: 'Trace text' })
}

async function traced(ui: Ui, address: string, theme: Theme = 'light'): Promise<Page> {
  const page = await ui.open(address, { colorScheme: theme })
  await casesListed(page)
  await results(page).verifyAll.click()
  await expect.poll(async () => {
    return (await statesOf(results(page).rows, 'status-')).every((state) => {
      return state === 'passed' || state === 'failed'
    })
  }, { timeout: 60_000 }).toBe(true)
  await expect.poll(async () => {
    return views(page).count()
  }).toBe(1)
  return page
}

// the editor renders only the lines in view, each at its line's place, so they are read in the order of their place
async function shownLines(page: Page): Promise<string[]> {
  return page.evaluate(() => {
    const lines = document.querySelector('section.editor .view-lines')
    return [...(lines?.querySelectorAll<HTMLElement>('.view-line') ?? [])].sort((first, second) => {
      return parseFloat(first.style.top) - parseFloat(second.style.top)
    }).map((line) => {
      return line.textContent.replaceAll('\u00a0', ' ')
    })
  })
}

function caseTrace(page: Page) {
  return results(page).trace
}

function steps(page: Page) {
  return caseTrace(page).getByRole('list', { name: 'Steps' }).getByRole('listitem')
}

function views(page: Page) {
  return caseTrace(page).getByRole('group', { name: 'Views of the trace' })
}

function chosenView(page: Page): Promise<string> {
  return views(page).getByRole('button', { pressed: true }).innerText()
}

async function showView(page: Page, view: string): Promise<void> {
  await views(page).getByRole('button', { name: view, exact: true }).click()
  await expect.poll(async () => {
    return chosenView(page)
  }).toBe(view)
  await expect.poll(async () => {
    return viewContent(caseTrace(page), view).count()
  }, { timeout: 30_000 }).toBeGreaterThan(0)
  expect(await caseTrace(page).getByRole('alert').count()).toBe(0)
}

describe('the trace of each language', () => {
  for (const [address, labels, cases] of [
    ['/language/level-crossing?library=gamma', ['Steps', 'Calls', 'Witness'], LAMP_CASES],
    ['/language/level-crossing?library=sysml', ['Steps', 'Calls', 'Witness'], LAMP_CASES],
    ['/gamma/level-crossing', ['Gamma trace', 'Steps', 'Calls', 'Witness'], GAMMA_CASES],
    ['/sysml/level-crossing', ['SysML trace', 'Steps', 'Calls', 'Witness'], SYSML_CASES],
  ] as const) {
    test(`opens ${address} on its own view and shows each of its views`, async ({ ui }) => {
      ui.backend.cases = cases
      const page = await traced(ui, address)

      expect(await chosenView(page)).toBe(labels[0])
      for (const view of [...labels.slice(1), labels[0]]) {
        await showView(page, view)
      }
    })
  }
})

describe('the views of a trace', () => {
  test('open a text view in the editor as a read-only tab, which a middle click closes', async ({ ui }) => {
    ui.backend.cases = GAMMA_CASES
    const page = await traced(ui, '/gamma/level-crossing')

    await caseTrace(page).getByRole('button', { name: 'Open', exact: true }).click()

    await expect.poll(async () => {
      return editor(page).selectedTab.innerText()
    }).toMatch(/\.trace\.get$/)
    const tab = editor(page).selectedTab
    await tab.click({ button: 'middle' })
    await expect.poll(async () => {
      return editor(page).tabs.allInnerTexts()
    }).toEqual([expect.stringMatching(/level-crossing\.gamma/)])
  })

  test('keep an open text tab readable once the server no longer has its document', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    let witness = ''
    ui.backend.answer('read', (request, stated) => {
      const text = stated()
      if (request.uri.endsWith('/witness.semantifyr')) {
        witness = text ?? ''
      }
      return text
    })
    const page = await traced(ui, '/language/level-crossing?library=gamma')
    await showView(page, 'Witness')
    await caseTrace(page).getByRole('button', { name: 'Open', exact: true }).click()
    await expect.poll(async () => {
      return editor(page).selectedTab.innerText()
    }).toMatch(/\.witness\.semantifyr$/)
    ui.backend.answer('read', () => {
      return null
    })

    await editor(page).tabs.first().click()
    await editor(page).tabs.nth(1).click()

    expect(witness).toContain('witness of')
    await expect.poll(async () => {
      const shown = await shownLines(page)
      return shown.length > 0 && shown.join('\n') === witness.split('\n').slice(0, shown.length).join('\n')
    }).toBe(true)
  })
})

describe('the chosen view of a trace', () => {
  test('stays chosen for the case selected next', async ({ ui }) => {
    ui.backend.cases = GAMMA_CASES
    const page = await traced(ui, '/gamma/level-crossing')
    await showView(page, 'Calls')
    await results(page).row(CAN_LIGHT).click()

    await expect.poll(async () => {
      return caseTrace(page).innerText()
    }).toContain(CAN_LIGHT)
    expect(await chosenView(page)).toBe('Calls')
  })
})

describe('the text of a trace in its view', () => {
  test('stays shown after the extension host lets go of its document', async ({ ui }) => {
    ui.backend.cases = SYSML_CASES
    const page = await ui.open('/sysml/level-crossing')
    await page.clock.install()
    await casesListed(page)
    await results(page).verifyAll.click()
    const text = caseTrace(page).getByRole('region', { name: 'Trace text' }).locator('.view-lines')
    await expect.poll(async () => {
      return text.innerText()
    }, { timeout: 60_000 }).toContain('Trace')

    await page.clock.fastForward('04:00')

    expect(await caseTrace(page).getByRole('region', { name: 'Trace text' }).locator('.monaco-editor').count()).toBe(1)
    expect(await text.innerText()).toContain('Trace')
  })
})

describe('a trace text over a scrolled model', () => {
  test('opens as a tab with none of the model\'s sticky lines over it, and the model tab shows them again', async ({ ui }) => {
    ui.backend.cases = SYSML_CASES
    const page = await traced(ui, '/sysml/level-crossing')
    const sticky = editor(page).area.locator('.sticky-widget')
    await editor(page).area.locator('.view-line', { hasText: 'port def Sensors {' }).first().click()
    await page.keyboard.press('PageDown')
    await expect.poll(async () => {
      return (await sticky.innerText()).replace(/\s+/g, ' ')
    }, { timeout: 30_000 }).not.toBe('')

    await caseTrace(page).getByRole('button', { name: 'Open', exact: true }).click()
    await expect.poll(async () => {
      return editor(page).selectedTab.innerText()
    }).toMatch(/Trace\.sysml$/)
    await expect.poll(async () => {
      return editor(page).lines.innerText()
    }, { timeout: 30_000 }).toContain('Trace')
    expect(await sticky.innerText()).toBe('')
    await editor(page).tabs.first().click()

    await expect.poll(async () => {
      return (await sticky.innerText()).replace(/\s+/g, ' ')
    }).toContain('port def Sensors')
  })
})

describe('the documents control', () => {
  test('filters the long list of the SysML library files the worker holds, Semantifyr\'s among them', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/sysml/level-crossing')
    await casesListed(page)
    await page.getByRole('button', { name: 'Read-only documents' }).click()
    const filter = page.getByRole('searchbox', { name: 'Filter the library files' })
    const standard = page.getByRole('group', { name: 'SysML library' }).getByRole('button')

    await filter.fill('scalarvalues')
    await expect.poll(async () => {
      return standard.allInnerTexts()
    }).toEqual([expect.stringMatching(/^ScalarValues\.kerml/)])

    await filter.fill('verification.sysml')
    await expect.poll(async () => {
      return standard.allInnerTexts()
    }).toEqual([expect.stringMatching(/^Verification\.sysml/)])
  })

  test('lists the library documents the session holds', async ({ ui }) => {
    ui.backend.answer('libraries', () => {
      return { builtin: [BUILTIN_LIBRARY_URI], semantic: ['file:///workspace/Library/Ports.semantifyr'] }
    })
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/gamma/level-crossing')
    await casesListed(page)
    await page.getByRole('button', { name: 'Read-only documents' }).click()

    await expect.poll(async () => {
      return page.getByRole('group', { name: 'Semantic library, in Semantifyr' }).getByRole('button').allInnerTexts()
    }).toEqual(['Ports.semantifyr'])
  })

  test('says where the session\'s libraries would be that they could not be listed', async ({ ui }) => {
    ui.backend.answer('libraries', () => {
      throw new Error('the libraries are unreadable')
    })
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/gamma/level-crossing')
    await casesListed(page)
    await page.getByRole('button', { name: 'Read-only documents' }).click()

    await expect.poll(async () => {
      return page.getByText(DOCUMENTS.unlisted.session, { exact: true }).count()
    }).toBe(1)
    expect(await page.getByRole('group', { name: 'Semantifyr standard library' }).count()).toBe(0)
  })

  test('lists the documents of the selected case and follows the selection', async ({ ui }) => {
    ui.backend.cases = [
      withGammaTrace(failing(`lamp::${NEVER_LIT}`, lineOf(LAMP, `class ${NEVER_LIT} : Lamp {`))),
      passing(`lamp::${CAN_LIGHT}`, lineOf(LAMP, `class ${CAN_LIGHT} : Lamp {`), null),
    ]
    const page = await traced(ui, '/gamma/level-crossing')
    const entries = async (): Promise<number> => {
      await page.getByRole('button', { name: 'Read-only documents' }).click()
      const enabled = await page.getByRole('group', { name: 'Selected case' }).getByRole('button', { disabled: false }).count()
      await page.keyboard.press('Escape')
      return enabled
    }
    const first = await entries()

    await results(page).rows.nth(1).click()
    await expect.poll(async () => {
      return results(page).rows.nth(1).getAttribute('aria-selected')
    }).toBe('true')

    const second = await entries()
    expect(second).toBeLessThan(first)
  })
})

function call(self: string, transition: string, calls: ReportCall[] = []): ReportCall {
  return { self: `root.${self}`, transition: `lamp::${transition}`, arguments: {}, calls }
}

function values(lit: boolean, broken: boolean, on: boolean) {
  return { values: { 'root.lamp.lit': lit, 'root.lamp.broken': broken, 'root.switch.on': on } }
}

const RECORDED_CALLS = [
  [
    call('switch', 'Switch::press', [
      call('lamp', 'Lamp::light'),
    ]),
  ],
  [
    call('lamp', 'Lamp::break'),
  ],
  [
    call('switch', 'Switch::press'),
  ],
]

const ELAPSED = [
  1,
  '3/2',
  0,
] as const

// a switch that lights its lamp, which then breaks, every call recorded and every step timed
const RECORDED: ReportTrace = {
  variables: [],
  initial: { state: 0, calls: [] },
  states: [
    values(false, false, false),
    values(true, false, true),
    values(false, true, true),
    values(false, true, false),
  ],
  steps: RECORDED_CALLS.map((calls, index) => {
    return { source: index, target: index + 1, elapsed: ELAPSED[index]!, calls }
  }),
}

function callsIn(calls: readonly ReportCall[]): number {
  return calls.reduce((sum, recorded) => {
    return sum + 1 + callsIn(recorded.calls)
  }, 0)
}

const SURFACES = [
  'body',
  '.monaco-editor',
]

const TRACE_AREA: Bounds = {
  surfaces: SURFACES,
  inView: [
    '.case-trace',
  ],
  whole: [
    '.step-item',
    '.step-start-line',
    '.step-variable',
    '.run-line',
  ],
}

describe('the layout of a trace', () => {
  for (const theme of THEMES) {
    test(`lays out each view of a recorded, timed trace in the results column, and a trace without calls, in the ${theme} theme`, async ({ ui }) => {
      const [neverLit, canLight] = LAMP_CASES
      ui.backend.cases = [
        statedCase(neverLit!.id, neverLit!.line, reportFor(neverLit!.id, { verdict: 'Failed', backendId: 'theta', seconds: 2.9, soundness: 'UnderApproximating', trace: RECORDED }), validWitness(neverLit!.id)),
        canLight!,
      ]
      const page = await ui.open('/language/level-crossing?library=gamma', { colorScheme: theme })
      await casesListed(page)
      await results(page).verifyAll.click()
      await expect.poll(async () => {
        return steps(page).count()
      }).toBe(RECORDED.states.length)

      expect(await steps(page).and(page.locator('.is-final.status-failed')).count()).toBe(1)
      await expectFits(page, theme, TRACE_AREA)
      await caseTrace(page).getByRole('button', { name: 'Every variable at step 2' }).click()
      await expect.poll(async () => {
        return steps(page).filter({ has: page.getByRole('button', { expanded: true }) }).locator('.step-variable').count()
      }).toBe(Object.keys(RECORDED.states[0]!.values).length)
      expect(await steps(page).filter({ has: page.getByRole('button', { expanded: true }) }).locator('.step-variable.is-changed').count(), 'the variables the step changed').toBe(2)
      await expectFits(page, theme, TRACE_AREA)
      await showView(page, 'Calls')
      expect(await page.evaluate(() => {
        const found: string[] = []
        const bands = [...document.querySelectorAll('.band-fill')].map((band) => {
          return band.getBoundingClientRect()
        })
        for (const label of document.querySelectorAll('.call-arrow-label')) {
          const [line, head] = [...label.parentElement!.querySelectorAll('path')].map((path) => {
            return path.getBoundingClientRect()
          })
          const box = label.getBoundingClientRect()
          if (box.left < Math.min(line!.left, head!.left) - 0.5 || box.right > Math.max(line!.right, head!.right) + 0.5) {
            found.push(`the label ${label.textContent} runs out of its arrow`)
          }
        }
        document.querySelectorAll('[role="img"][aria-label^="elapsed"]').forEach((time, index) => {
          const clock = time.getBoundingClientRect()
          if (clock.top < bands[index]!.bottom - 0.5 || clock.bottom > bands[index + 1]!.top + 0.5) {
            found.push(`the time of step ${index + 1} is not between its steps`)
          }
        })
        return found
      })).toEqual([])
      expect(await caseTrace(page).locator('.call-arrow.from-environment').count(), 'the environment calls the root in every step').toBe(await caseTrace(page).locator('.band').count())
      expect(await caseTrace(page).locator('.call-arrow:not(.from-environment)').count(), 'an arrow for every recorded call').toBe(callsIn(RECORDED_CALLS.flat()))
      expect(await caseTrace(page).getByRole('img', { name: /^elapsed / }).count(), 'the time of every step').toBe(ELAPSED.length)
      await expectFits(page, theme, TRACE_AREA)
      await showView(page, 'Witness')
      expect(await caseTrace(page).getByRole('region', { name: 'Trace text' }).evaluate((traceEditor) => {
        return traceEditor.querySelector('.view-lines')!.scrollWidth <= traceEditor.clientWidth
      }), 'the trace text wraps').toBe(true)
      await expectFits(page, theme, TRACE_AREA)
      await showView(page, 'Calls')
      await results(page).row(CAN_LIGHT).click()

      await expect.poll(async () => {
        return caseTrace(page).getByRole('note').count()
      }).toBe(1)
      expect(await caseTrace(page).getByRole('region', { name: 'Calls' }).count()).toBe(0)
      await expectFits(page, theme, TRACE_AREA)
    })
  }
})

for (const theme of THEMES) {
  describe(`the layout of the documents menu in the ${theme} theme`, () => {
    test('holds the long list of the SysML library files in a scroller inside the viewport, each name inside it, and opens the witness of the selected case', async ({ ui }) => {
      ui.backend.cases = SYSML_CASES
      const page = await traced(ui, '/sysml/level-crossing', theme)

      await page.getByRole('button', { name: 'Read-only documents' }).click()

      await expect.poll(async () => {
        return page.getByRole('group', { name: 'SysML library' }).getByRole('button').count()
      }).toBeGreaterThan(10)
      expect(await page.evaluate(() => {
        const found: string[] = []
        const menu = document.querySelector('.documents-menu')!.getBoundingClientRect()
        const list = document.querySelector('.documents-list')!
        if (list.scrollHeight <= list.clientHeight) {
          found.push('the list does not scroll inside the menu')
        }
        for (const detail of document.querySelectorAll<HTMLElement>('.documents-menu .menu-item-detail')) {
          if (detail.getBoundingClientRect().right > menu.right) {
            found.push(`${detail.innerText} runs out of the menu`)
          }
        }
        return found
      })).toEqual([])
      await expectFits(page, theme, {
        surfaces: SURFACES,
        inView: [
          '.documents-menu',
        ],
      })
      await page.getByRole('group', { name: 'Selected case' }).getByRole('button', { name: /\.witness\.semantifyr$/ }).click()
      await expect.poll(async () => {
        return editor(page).selectedTab.innerText()
      }).toMatch(/\.witness\.semantifyr$/)
      await expect.poll(async () => {
        return (await editor(page).lines.innerText()).replaceAll('\u00a0', ' ')
      }, { timeout: 30_000 }).toContain('witness of')
    })
  })
}
