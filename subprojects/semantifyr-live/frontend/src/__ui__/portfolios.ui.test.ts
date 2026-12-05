/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { LAMP_CASES, NEVER_LIT } from './fake/defaults'
import { casesListed, results, statesOf, test } from './harness'

const LEVEL_CROSSING = '/language/level-crossing?library=gamma'

async function choose(page: Page, kind: 'Verification' | 'Validation', portfolio: string): Promise<void> {
  await page.getByRole('button', { name: 'Portfolios and validation' }).click()
  await page.getByRole('dialog', { name: 'Portfolios and validation' }).getByRole('button', { name: new RegExp(`^${kind}`) }).click()
  await page.getByRole('menuitemradio', { name: new RegExp(`^${portfolio}`) }).click()
  await page.keyboard.press('Escape')
}

function portfoliosOf(commands: unknown[]): (string | undefined)[] {
  return commands.map((argument) => {
    return (argument as { portfolio?: string }).portfolio
  })
}

describe('the portfolio settings', () => {
  test('send the verification portfolio with each run and the validation portfolio with the validation that follows a trace', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open(LEVEL_CROSSING)
    await casesListed(page)
    await choose(page, 'Verification', 'Theta')
    await choose(page, 'Validation', 'Spin')

    await results(page).verifyAll.click()

    await expect.poll(async () => {
      return results(page).column.getByRole('img', { name: 'validated', exact: true }).count()
    }).toBe(2)
    const session = ui.backend.session()
    expect(portfoliosOf(session.commands('oxsts.case.verify'))).toEqual(['theta', 'theta'])
    expect(portfoliosOf(session.commands('oxsts.case.validateWitness'))).toEqual(['spin-safe-dfs', 'spin-safe-dfs'])
  })

  test('with automatic validation off validate nothing, and a row validates its case when asked', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open(LEVEL_CROSSING)
    await casesListed(page)
    await page.getByRole('button', { name: 'Portfolios and validation' }).click()
    await page.getByRole('switch', { name: 'Validate automatically' }).click()
    await page.keyboard.press('Escape')

    await results(page).verifyAll.click()
    await expect.poll(async () => {
      return statesOf(results(page).rows, 'status-')
    }).toEqual(['failed', 'passed'])
    const validate = results(page).row(NEVER_LIT).getByRole('button', { name: `Validate ${NEVER_LIT}` })
    await expect.poll(async () => {
      return validate.count()
    }).toBe(1)
    expect(ui.backend.session().commands('oxsts.case.validateWitness')).toEqual([])

    await validate.click()

    await expect.poll(async () => {
      return results(page).row(NEVER_LIT).getByRole('img', { name: 'validated', exact: true }).count()
    }).toBe(1)
    expect(portfoliosOf(ui.backend.session().commands('oxsts.case.validateWitness'))).toEqual(['smart'])
  })

  test('show a validation that fails on its row, which validates again when asked', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    ui.backend.answer('validate', (_request, stated) => {
      return { ...stated(), status: 'invalid', message: 'The witness does not reproduce the violation' }
    })
    const page = await ui.open(LEVEL_CROSSING)
    await casesListed(page)

    await results(page).verifyAll.click()

    await expect.poll(async () => {
      return results(page).row(NEVER_LIT).getByRole('img', { name: /^validation failed/ }).count()
    }).toBe(1)
    ui.backend.answers = {}
    await results(page).row(NEVER_LIT).getByRole('button', { name: `Validate again ${NEVER_LIT}` }).click()
    await expect.poll(async () => {
      return results(page).row(NEVER_LIT).getByRole('img', { name: 'validated', exact: true }).count()
    }).toBe(1)
  })
})
