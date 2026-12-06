/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { editorKeysOf } from '../__browser__/testBrowser'
import { clickToken, LIVE_URL, SLOW, test, verifyAll } from './browser'

function results(page: Page) {
  const column = page.getByRole('complementary', { name: 'Verification cases' })
  return {
    cases: column.getByRole('row'),
    verifyAll: column.getByRole('button', { name: 'Verify all', exact: true }),
    trace: page.getByRole('region', { name: 'Trace' }).getByRole('group', { name: 'Views of the trace' }),
  }
}

describe('each language on the running image', () => {
  for (const address of [
    '/sysml/level-crossing',
    '/gamma/level-crossing',
    '/language/modeling-and-verification',
  ]) {
    test(`verifies every case of ${address} and opens a trace`, async ({ flow }) => {
      const page = await flow.open(address)
      const { cases, verifyAll: button, trace } = results(page)

      await verifyAll(cases, button)

      await expect.poll(async () => {
        return trace.count()
      }, { timeout: 30_000 }).toBe(1)
    })
  }
})

describe('the SysML v2 language server of the fork, in the page', () => {
  test('answers the editor', async ({ flow }) => {
    const page = await flow.open('/sysml/level-crossing')
    await expect.poll(async () => {
      return page.getByRole('contentinfo').getByRole('status').innerText()
    }, { timeout: SLOW }).toMatch(/^Ready/)

    await clickToken(page, 'port sensors : ~Sensors;', 'Sensors')
    const { command } = await editorKeysOf(page)
    await page.keyboard.press(`${command}+k`)
    await page.keyboard.press(`${command}+i`)

    await expect.poll(async () => {
      return page.locator('.monaco-hover').filter({ visible: true }).innerText()
    }, { timeout: 30_000 }).toContain('Sensors')
  })
})

describe('the verifying embed in a frame', () => {
  test('verifies, opens the first trace by itself and grows the frame with a trace opened again', async ({ flow }) => {
    const page = await flow.open('/api/health', { width: 900, height: 900 })
    await page.setContent(`
      <iframe src="${LIVE_URL}/gamma/level-crossing?view=embed" style="width: 760px; height: 600px; border: 0"></iframe>
      <script>
        window.heights = []
        window.addEventListener('message', (event) => {
          if (event.data && event.data.type === 'semantifyr-live:height') {
            window.heights.push(event.data.height)
          }
        })
      </script>
    `)
    const heights = async (): Promise<number[]> => {
      return page.evaluate(() => {
        return (window as unknown as { heights: number[] }).heights
      })
    }
    const frame = page.frameLocator('iframe')

    await verifyAll(frame.getByRole('list', { name: 'Verification cases' }).locator('> [role="listitem"]'), frame.getByRole('button', { name: 'Verify all', exact: true }))
    const withTrace = frame.getByRole('list', { name: 'Verification cases' }).getByRole('button').first()
    await expect.poll(async () => {
      return withTrace.getAttribute('aria-expanded')
    }, { timeout: 30_000 }).toBe('true')
    await withTrace.click()
    await expect.poll(async () => {
      return frame.getByRole('region', { name: /^Trace of / }).count()
    }, { timeout: 30_000 }).toBe(0)
    const before = (await heights()).at(-1) ?? 0
    await withTrace.click()

    await expect.poll(async () => {
      return (await heights()).at(-1) ?? 0
    }, { timeout: 30_000 }).toBeGreaterThan(before)
  })
})
