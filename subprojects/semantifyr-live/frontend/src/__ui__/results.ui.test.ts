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
import { COUNT_GROUPS, type CountFilter } from '../shells/shellState'
import { CAN_LIGHT, LAMP_CASES, NEVER_LIT, PORTFOLIOS } from './fake/defaults'
import { CaseGates } from './gate'
import { casesListed, editor, results, statesOf, test, type Ui } from './harness'

const LEVEL_CROSSING = '/language/level-crossing?library=gamma'

function labelOf(group: CountFilter): string {
  return COUNT_GROUPS.find((candidate) => {
    return candidate.group === group
  })!.label
}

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
    const held = new CaseGates()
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
    const verdicts: Partial<Record<CountFilter, number>> = {
      passed: 1,
      failed: 1,
    }
    for (const { group, label } of COUNT_GROUPS) {
      await expect.poll(async () => {
        return results(page).column.getByRole('button', { name: `${label}: ${verdicts[group] ?? 0}` }).count()
      }).toBe(group === 'waiting' ? 0 : 1)
    }
  })

  test('are filtered by a count and shown again by Show all', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await opened(ui)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['failed', 'passed'])

    await results(page).column.getByRole('button', { name: `${labelOf('failed')}: 1` }).click()

    expect(await rowStates(page)).toEqual(['failed'])
    expect(await results(page).column.getByRole('note').count()).toBe(1)
    await page.getByRole('button', { name: 'Show all' }).click()
    expect(await rowStates(page)).toEqual(['failed', 'passed'])
    expect(await results(page).column.getByRole('note').count()).toBe(0)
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

  test('show the install hints of a portfolio no backend of which can run under the reason the server gives', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const unavailable = { reason: 'No backend can run: theta-xsts-cli is not on PATH and spin is not on PATH', hints: ['Put theta-xsts-cli on PATH.', 'Install Spin.'] }
    ui.backend.rest('GET /api/portfolios', () => {
      return {
        status: 200,
        body: {
          ...PORTFOLIOS,
          portfolios: PORTFOLIOS.portfolios.map((portfolio) => {
            return { ...portfolio, unavailable }
          }),
        },
      }
    })
    ui.backend.answer('verify', (_request, stated) => {
      return { ...stated(), status: 'inconclusive', message: unavailable.reason, portfolioId: PORTFOLIOS.defaultPortfolio, report: null, witnessUri: null }
    })
    const page = await opened(ui)

    await results(page).verifyAll.click()

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['inconclusive', 'inconclusive'])
    expect((await results(page).row(CAN_LIGHT).innerText()).split('\n')).toEqual(expect.arrayContaining([unavailable.reason, ...unavailable.hints]))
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

describe('cancelling', () => {
  test('one case from its row cancels that case', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const held = new CaseGates()
    ui.backend.answer('verify', held.verify)
    const page = await opened(ui)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return [...held.started].sort()
    }).toEqual([NEVER_LIT, CAN_LIGHT].sort())

    await results(page).row(NEVER_LIT).getByRole('button', { name: `Cancel ${NEVER_LIT}` }).click()

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['not-run', 'running'])
    held.open(CAN_LIGHT)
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
    const held = new CaseGates()
    ui.backend.answer('verify', held.verify)
    const page = await opened(ui)
    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return [...held.started].sort()
    }).toEqual([NEVER_LIT, CAN_LIGHT].sort())

    await results(page).row(CAN_LIGHT).click()
    held.open(NEVER_LIT, CAN_LIGHT)

    await expect.poll(async () => {
      return rowStates(page)
    }).toEqual(['failed', 'passed'])
    expect(await results(page).row(CAN_LIGHT).getAttribute('aria-selected')).toBe('true')
  })
})

describe('Verify all', () => {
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
