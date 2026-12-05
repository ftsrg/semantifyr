/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect } from 'vitest'

import { FLAVORS, LAMP_CASES } from './fake/defaults'
import type { Page } from 'playwright'

import { casesListed, editor, results, test } from './harness'

const TERMINATED = 4000
const TOO_MANY_SESSIONS = 4429
const SERVER_RESTARTING = 1001

function connection(page: Page) {
  return page.getByRole('button', { name: /^Live\b/ })
}

describe('a server that does not answer at page load', () => {
  for (const [address, text] of [
    ['/sysml/level-crossing', 'part def'],
    ['/gamma/level-crossing', 'statechart'],
    ['/language/modeling-and-verification', 'LightColor'],
  ] as const) {
    test(`shows the model of ${address} and retries until it answers`, async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      let reachable = false
      ui.backend.rest('GET /api/flavors', () => {
        return reachable ? { status: 200, body: FLAVORS } : 'unreachable'
      })
      const page = await ui.open(address)

      await expect.poll(async () => {
        return connection(page).innerText()
      }).toContain('retrying')
      await expect.poll(async () => {
        return editor(page).area.innerText()
      }).toContain(text)
      expect(ui.backend.sessions).toEqual([])

      reachable = true

      await casesListed(page)
      expect(ui.backend.sessions.length).toBeGreaterThan(0)
    })
  }
})

describe('a session the server refuses', () => {
  test('is retried, said at the indicator, and starts once the server takes it', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    let refusals = 1
    ui.backend.connect = () => {
      if (refusals > 0) {
        refusals--
        return { code: TOO_MANY_SESSIONS, reason: 'Too many sessions' }
      }
      return 'accept'
    }
    const page = await ui.open('/language/modeling-and-verification')

    await expect.poll(async () => {
      return connection(page).innerText()
    }).toContain('refused, retrying')
    await casesListed(page)

    expect(ui.backend.sessions.map((session) => {
      return session.closed?.code ?? 'open'
    })).toEqual([TOO_MANY_SESSIONS, 'open'])
  })
})

describe('a session the server terminates', () => {
  test('shows a warning with Reconnect, which starts a new session', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/modeling-and-verification')
    await casesListed(page)

    ui.backend.session().close(TERMINATED, 'Session terminated by an administrator')

    await expect.poll(async () => {
      return results(page).status.getAttribute('class')
    }).toContain('is-warning')

    await results(page).status.getByRole('button', { name: 'Reconnect', exact: true }).click()

    await expect.poll(async () => {
      return ui.backend.sessions.length
    }).toBe(2)
    await casesListed(page)
  })
})

describe('a server restart', () => {
  test('shows a warning with Reconnect now while the page reconnects, and a new session starts', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    const page = await ui.open('/language/modeling-and-verification')
    await casesListed(page)
    let restarting = true
    ui.backend.connect = () => {
      return restarting ? { code: SERVER_RESTARTING, reason: 'Server restarting' } : 'accept'
    }

    ui.backend.session().close(SERVER_RESTARTING, 'Server restarting')

    await expect.poll(async () => {
      return results(page).status.getAttribute('class')
    }).toContain('is-warning')
    expect(await results(page).status.getByRole('button', { name: 'Reconnect now' }).count()).toBe(1)

    restarting = false

    await expect.poll(async () => {
      return connection(page).getAttribute('title')
    }).toMatch(/^Connected to /)
  })
})
