/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import type { AdminConfigResponse, AdminStatusResponse, AdminWhoamiResponse } from '../lib/api/types'
import { fakeSession } from '../__tests__/fixtures/sessions'
import type { RestAnswer } from './fake/backend'
import { test, type Ui } from './harness'
import { expectFits, THEMES, type Bounds } from './layout'

const CONFIG: AdminConfigResponse = {
  sessionManager: {
    maxSessionsGlobal: 256,
  },
  verification: {
    concurrency: 4,
    timeout: 'PT5M',
    maxPendingPerSession: 32,
  },
  portfolios: [
    {
      id: 'smart',
      backends: [
        'theta',
        'spin',
      ],
    },
  ],
}

const RUNNING = 'verification-3'

const SIGN_IN = 'https://auth.example/sign-in'

function status(): AdminStatusResponse {
  return {
    sessions: [
      fakeSession({ sessionId: 'session-1' }),
      fakeSession({
        sessionId: 'session-2',
        runningCount: 1,
        activeVerifications: [
          { verificationId: RUNNING, portfolioId: 'smart', kind: 'Verify', state: 'Running', elapsed: 'PT2S' },
        ],
      }),
      fakeSession({ sessionId: 'session-3', flavorId: 'gamma', languageId: 'gamma' }),
    ],
    load: { activeSessions: 3, maxSessions: 256, runningVerifications: 1, queuedVerifications: 0, verificationPermits: 4, uptime: 'PT1H' },
  }
}

function serveAdmin(ui: Ui, refused?: () => boolean): void {
  const served = status()
  const answer = (body: unknown): RestAnswer => {
    return refused?.() === true ? { status: 403 } : { status: 200, body }
  }
  ui.backend.rest('GET /api/admin/whoami', () => {
    const whoami: AdminWhoamiResponse = { user: refused?.() === true ? null : 'admin', grafana: null, signIn: SIGN_IN, signOut: null }
    return { status: 200, body: whoami }
  })
  ui.backend.rest('GET /api/admin/config', () => {
    return answer(CONFIG)
  })
  ui.backend.rest('GET /api/admin/status', () => {
    return answer(served)
  })
  ui.backend.rest('DELETE /api/admin/sessions/*', (request) => {
    const killed = decodeURIComponent(new URL(request.url()).pathname.split('/').at(-1) ?? '')
    served.sessions = served.sessions.filter((session) => {
      return session.sessionId !== killed
    })
    return { status: 200 }
  })
  ui.backend.rest('DELETE /api/admin/verifications/*', () => {
    return { status: 200 }
  })
}

function sessionRows(page: Page) {
  return page.locator('.admin-sessions .admin-session-row').filter({ has: page.getByRole('button', { name: 'Kill', exact: true }) })
}

function deleted(ui: Ui): string[] {
  return ui.backend.restCalls.filter((call) => {
    return call.method === 'DELETE'
  }).map((call) => {
    return call.path
  })
}

async function opened(ui: Ui): Promise<Page> {
  const page = await ui.open('/admin')
  await expect.poll(async () => {
    return sessionRows(page).count()
  }).toBe(status().sessions.length)
  return page
}

describe('the admin page', () => {
  test('kills a session after the second press', async ({ ui }) => {
    serveAdmin(ui)
    const page = await opened(ui)
    const row = sessionRows(page).first()

    await row.getByRole('button', { name: 'Kill', exact: true }).click()
    expect(deleted(ui)).toEqual([])
    await page.getByRole('button', { name: 'Kill session' }).click()

    await expect.poll(async () => {
      return deleted(ui)
    }).toEqual(['/api/admin/sessions/session-1'])
    await expect.poll(async () => {
      return sessionRows(page).count()
    }).toBe(status().sessions.length - 1)
  })

  test('cancels a verification of a session it opens', async ({ ui }) => {
    serveAdmin(ui)
    const page = await opened(ui)

    await sessionRows(page).nth(1).locator('.admin-session-toggle').click()
    await page.getByRole('list', { name: 'Verifications' }).getByRole('button', { name: 'Cancel' }).first().click()

    await expect.poll(async () => {
      return deleted(ui)
    }).toEqual([`/api/admin/verifications/${RUNNING}`])
  })

  test('says a refusal of the admin API in words, links to sign-in, and tries again when asked', async ({ ui }) => {
    let refused = true
    serveAdmin(ui, () => {
      return refused
    })
    const page = await ui.open('/admin')

    await expect.poll(async () => {
      return page.getByTestId('admin-refused').innerText()
    }).toContain('Not signed in')
    await expect.poll(async () => {
      return page.getByRole('link', { name: 'Sign in' }).getAttribute('href')
    }).toBe(SIGN_IN)
    refused = false
    await page.getByRole('button', { name: 'Try again' }).click()

    await expect.poll(async () => {
      return sessionRows(page).count()
    }).toBe(status().sessions.length)
  })
})

const ADMIN: Bounds = {
  inView: [
    '.admin-header-group',
    '.admin-figure',
    '.admin-panel-header',
  ],
  whole: [
    '.admin-header-group',
    '.admin-figure',
    '.admin-panel-header',
  ],
}

for (const theme of THEMES) {
  describe(`the admin page's layout in the ${theme} theme`, () => {
    test('lays out the sessions, an open one, a filter with and without matches and a paused refresh', async ({ ui }) => {
      serveAdmin(ui)
      const page = await ui.open('/admin', { colorScheme: theme })
      await expect.poll(async () => {
        return sessionRows(page).count()
      }).toBe(status().sessions.length)

      await expectFits(page, theme, ADMIN)
      await sessionRows(page).nth(1).locator('.admin-session-toggle').click()
      await expect.poll(async () => {
        return page.locator('.admin-session.is-open').count()
      }).toBe(1)
      await expectFits(page, theme, ADMIN)
      await page.getByLabel('Filter sessions').fill('gamma')
      await expect.poll(async () => {
        return sessionRows(page).count()
      }).toBe(1)
      await expectFits(page, theme, ADMIN)
      await page.getByLabel('Filter sessions').fill('nothing here')
      await expect.poll(async () => {
        return page.getByTestId('sessions-unmatched').count()
      }).toBe(1)
      await expectFits(page, theme, ADMIN)
      await page.getByRole('button', { name: 'Pause auto-refresh' }).click()
      await expect.poll(async () => {
        return page.getByRole('button', { name: 'Resume auto-refresh' }).count()
      }).toBe(1)
      await expectFits(page, theme, ADMIN)
    })

    test('lays out a server without sessions', async ({ ui }) => {
      serveAdmin(ui)
      ui.backend.rest('GET /api/admin/status', () => {
        return { status: 200, body: { ...status(), sessions: [] } }
      })
      const page = await ui.open('/admin', { colorScheme: theme })

      await expect.poll(async () => {
        return page.getByTestId('sessions-empty').count()
      }).toBe(1)
      await expectFits(page, theme, ADMIN)
    })

    test('lays out an open session at a tablet\'s width', async ({ ui }) => {
      serveAdmin(ui)
      const page = await ui.open('/admin', { width: 768, height: 1024, colorScheme: theme })
      await expect.poll(async () => {
        return sessionRows(page).count()
      }).toBe(status().sessions.length)

      await sessionRows(page).nth(1).locator('.admin-session-toggle').click()

      await expect.poll(async () => {
        return page.locator('.admin-session.is-open .admin-verifications').count()
      }).toBe(1)
      await expectFits(page, theme, ADMIN)
    })
  })
}
