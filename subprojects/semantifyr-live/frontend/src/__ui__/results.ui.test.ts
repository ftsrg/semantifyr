/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { VerificationCaseSpecification } from '@semantifyr/editor-common'
import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { editorKeysOf } from '../__browser__/testBrowser'
import { problemsLabel } from '../texts'
import { CAN_LIGHT, LAMP_CASES, NEVER_LIT, PORTFOLIOS } from './fake/defaults'
import { gate, Held } from './gate'
import { casesListed, editor, results, statesOf, test, type Ui } from './harness'

const LEVEL_CROSSING = '/language/level-crossing?library=gamma'

async function rowStates(page: Page): Promise<string[]> {
  return statesOf(results(page).rows, 'status-')
}

async function opened(ui: Ui, address = LEVEL_CROSSING): Promise<Page> {
  const page = await ui.open(address, { height: 2000 })
  await casesListed(page)
  return page
}

describe('the rows', () => {
  test('go from not run through running and queued to their verdicts, and the counts follow', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const held = new Held()
    ui.backend.answer('verify', held.verify)
    const page = await opened(ui)
    expect(await rowStates(page)).toEqual(['not-run', 'not-run'])

    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return (await rowStates(page)).every((state) => {
        return state === 'running' || state === 'queued'
      })
    }).toBe(true)
    held.open(NEVER_LIT, CAN_LIGHT)

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['failed', 'passed'])
    for (const count of ['Passed: 1', 'Failed: 1', 'Inconclusive: 0', 'Error: 0']) {
      await expect.poll(async () => {
        return results(page).column.getByRole('button', { name: count }).count()
      }).toBe(1)
    }
  })

  test('are filtered by a count and shown again by Show all', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await opened(ui)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['failed', 'passed'])

    await results(page).column.getByRole('button', { name: 'Failed: 1' }).click()

    expect(await rowStates(page)).toEqual(['failed'])
    await expect.poll(async () => {
      return results(page).column.getByRole('note').innerText()
    }).toContain('Showing 1 of 2')
    await page.getByRole('button', { name: 'Show all' }).click()
    expect(await rowStates(page)).toEqual(['failed', 'passed'])
  })

  test('show the reason the server gives for a broken run', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    ui.backend.answer('verify', (_request, stated) => {
      return { ...stated(), status: 'errored', message: 'The backend crashed', report: null, witnessUri: null }
    })
    const page = await opened(ui)

    await results(page).verifyAll.click()

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['error', 'error'])
    expect(await results(page).row(CAN_LIGHT).innerText()).toContain('The backend crashed')
  })
})

describe('a single run', () => {
  test('runs the case of its row alone and selects it', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await opened(ui)

    await results(page).row(CAN_LIGHT).getByRole('button', { name: `Run ${CAN_LIGHT}` }).click()

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['not-run', 'passed'])
    expect(ui.backend.session().commands('oxsts.case.verify')).toHaveLength(1)
    await expect.poll(async () => {
      return results(page).row(CAN_LIGHT).getAttribute('aria-selected')
    }).toBe('true')
  })

  test('runs a case not run from its margin mark, and a mark of a result selects its case', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open(LEVEL_CROSSING, { height: 5800 })
    await casesListed(page)
    const { marks } = editor(page)
    await expect.poll(async () => {
      return marks.count()
    }).toBe(2)

    await marks.first().click()

    await expect.poll(async () => {
      return statesOf(marks, 'verdict-glyph-')
    }).toEqual(['failed', 'not-run'])
    expect(ui.backend.session().commands('oxsts.case.verify')).toHaveLength(1)
    await results(page).row(CAN_LIGHT).click()
    await marks.first().click()
    await expect.poll(async () => {
      return results(page).row(NEVER_LIT).getAttribute('aria-selected')
    }).toBe('true')
    expect(ui.backend.session().commands('oxsts.case.verify')).toHaveLength(1)
  })
})

describe('the server\'s queue', () => {
  test('shows a case the server holds in its queue as queued, and running once the server runs it', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const queue = gate()
    const held = new Held()
    ui.backend.answer('queue', async (request) => {
      await Promise.race([
        queue.passed,
        new Promise<void>((resolve) => {
          request.signal.addEventListener('abort', () => {
            resolve()
          })
        }),
      ])
    })
    ui.backend.answer('verify', held.verify)
    const page = await opened(ui)

    await results(page).row(NEVER_LIT).getByRole('button', { name: `Run ${NEVER_LIT}` }).click()
    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['queued', 'not-run'])

    queue.open()
    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['running', 'not-run'])
    held.open(NEVER_LIT)
  })
})

describe('cancelling', () => {
  test('one case from its row cancels that case', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const held = new Held()
    ui.backend.answer('verify', held.verify)
    const page = await opened(ui)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return [...held.started].sort()
    }).toEqual([NEVER_LIT, CAN_LIGHT].sort())

    await results(page).row(NEVER_LIT).getByRole('button', { name: `Cancel ${NEVER_LIT}` }).click()

    await expect.poll(async () => {
      return results(page).row(NEVER_LIT).innerText()
    }).toContain('cancelled')
    held.open(CAN_LIGHT)
  })

  test('all with the Cancel button ends the run with nothing verified', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    ui.backend.answer('verify', new Held().verify)
    const page = await opened(ui)
    await results(page).verifyAll.click()

    await results(page).cancel.click()

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['not-run', 'not-run'])
  })
})

describe('the case list', () => {
  test('finds the cases again after an edit in the editor', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await opened(ui)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['failed', 'passed'])
    let edited: (cases: VerificationCaseSpecification[]) => VerificationCaseSpecification[] = (cases) => {
      return cases
    }
    ui.backend.answer('discover', async (_request, stated) => {
      return edited(stated())
    })
    edited = (cases) => {
      const [barrier] = cases
      return [{ ...barrier!, id: `${barrier!.id}Renamed`, label: `${barrier!.label}Renamed` }, ...cases.slice(1)]
    }

    await editor(page).lines.click()
    await page.keyboard.press((await editorKeysOf(page)).endOfDocument)
    await page.keyboard.type('\n')

    await expect.poll(async () => {
      return results(page).row(`${NEVER_LIT}Renamed`).count()
    }).toBe(1)
    expect(await results(page).rows.count()).toBe(2)
  })
})

describe('the selection after a run', () => {
  test('leaves a case the visitor selected during the run alone', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const held = new Held()
    ui.backend.answer('verify', held.verify)
    const page = await opened(ui)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return [...held.started].sort()
    }).toEqual([NEVER_LIT, CAN_LIGHT].sort())

    await results(page).row(CAN_LIGHT).click()
    held.open(NEVER_LIT, CAN_LIGHT)

    await expect.poll(async () => {
      return results(page).status.innerText()
    }).toContain('Done in')
    expect(await results(page).row(CAN_LIGHT).getAttribute('aria-selected')).toBe('true')
  })
})

describe('Verify all', () => {
  test('a case run from its row while the language server initializes waits, and starts once the model\'s first diagnostics arrive', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const diagnostics = gate()
    ui.backend.answer('diagnostics', async (_request, stated) => {
      await diagnostics.passed
      return stated()
    })
    const page = await opened(ui)

    await results(page).row(NEVER_LIT).getByRole('button', { name: `Run ${NEVER_LIT}` }).click()
    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['queued', 'not-run'])
    diagnostics.open()

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['failed', 'not-run'])
  })

  test('does not run with errors in the model, and the status line shows a problem', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    ui.backend.answer('diagnostics', () => {
      return [{ range: { start: { line: 0, character: 0 }, end: { line: 0, character: 7 } }, severity: 1, message: 'Something is wrong', source: 'semantifyr' }]
    })
    const page = await opened(ui)
    await expect.poll(async () => {
      return page.getByRole('button', { name: problemsLabel(1, 0) }).count()
    }).toBe(1)

    await results(page).verifyAll.click()

    await expect.poll(async () => {
      return results(page).status.getAttribute('class')
    }).toContain('is-problem')
    expect(await results(page).status.getByRole('button').count()).toBe(0)
    expect(ui.backend.session().commands('oxsts.case.verify')).toEqual([])
  })

  test('pressed before the portfolios arrived runs with the portfolio the server names', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const portfolios = gate()
    ui.backend.rest('GET /api/portfolios', async () => {
      await portfolios.passed
      return { status: 200, body: PORTFOLIOS }
    })
    const page = await ui.open(LEVEL_CROSSING)
    await expect.poll(async () => {
      return results(page).column.getByRole('button', { name: /^(Verify all|Cancel)$/ }).count()
    }).toBe(1)

    await results(page).verifyAll.click()
    expect(ui.backend.sessions).toEqual([])
    portfolios.open()

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['failed', 'passed'])
  })
})

const DRAGGED = 150

describe('the splitters of the desktop', () => {
  for (const [name, measure] of [
    ['Width of the results column', 'width'],
    ['Height of the case list', 'height'],
  ] as const) {
    test(`set the ${measure} a drag gives, and a double click returns it to its default`, async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const page = await opened(ui)
      const pane = measure === 'width' ? results(page).column : page.getByRole('grid', { name: 'Verification cases' })
      const sizeOf = async (): Promise<number> => {
        return Math.round((await pane.boundingBox())?.[measure] ?? 0)
      }
      const initial = await sizeOf()
      const splitter = page.getByRole('separator', { name })
      const box = (await splitter.boundingBox())!
      const middle = { x: box.x + box.width / 2, y: box.y + box.height / 2 }

      await page.mouse.move(middle.x, middle.y)
      await page.mouse.down()
      await page.mouse.move(measure === 'width' ? middle.x - DRAGGED : middle.x, measure === 'width' ? middle.y : middle.y + DRAGGED, { steps: 5 })
      await page.mouse.up()
      await expect.poll(async () => {
        return Math.abs(await sizeOf() - initial - DRAGGED)
      }, { message: 'the pane grows by the drag' }).toBeLessThanOrEqual(2)
      await splitter.dblclick()

      await expect.poll(async () => {
        return sizeOf()
      }).toBe(initial)
    })
  }
})
