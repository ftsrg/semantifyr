/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Browser, BrowserContext, Locator, Page } from 'playwright'
import { expect, inject, test as base } from 'vitest'

import { servedExamples, type ExampleLanguage, type ServedExample } from '../servedExamples'
import { compiledLabel, LANGUAGES, PRODUCT_NAME } from '../texts'
import { launchTestBrowser } from '../__browser__/testBrowser'
import { keepEvidence, recordEvidence } from './evidence'
import { FakeBackend } from './fake/backend'

export const LIVE_URL = inject('liveUrl')

export function servedExample(language: ExampleLanguage, id: string): ServedExample {
  const example = servedExamples[language].find((candidate) => {
    return candidate.id === id
  })
  if (example === undefined) {
    throw new Error(`live serves no ${language} example ${id}`)
  }
  return example
}

export function titleOf(language: ExampleLanguage, id: string, shownIn: ExampleLanguage = language): string {
  const label = servedExample(language, id).label
  const shown = shownIn === language ? label : compiledLabel(label, LANGUAGES[language]?.name ?? language)
  return `${shown} - ${LANGUAGES[shownIn]?.name ?? shownIn} - ${PRODUCT_NAME}`
}

interface OpenOptions {
  width?: number
  height?: number
  touch?: boolean
  colorScheme?: 'light' | 'dark'
  // the page's timers run on a clock the test can move forward
  clock?: boolean
  before?: () => void
  held?: { url: string, until: Promise<void> }
}

export interface Ui {
  backend: FakeBackend
  open: (address: string, options?: OpenOptions) => Promise<Page>
  host: (markup: string, options?: OpenOptions) => Promise<Page>
  context: () => BrowserContext
}

const DESKTOP = { width: 1440, height: 900 }

export const test = base.extend<{ ui: Ui, browser: Browser }>({
  browser: [
    // vitest reads the fixtures a fixture needs from the pattern of its first parameter, and this one needs none
    // eslint-disable-next-line no-empty-pattern
    async ({}, provide) => {
      const browser = await launchTestBrowser()
      await provide(browser)
      await browser.close()
    },
    { scope: 'worker' },
  ],
  ui: async ({ browser, task }, provide) => {
    const backend = new FakeBackend()
    const pageErrors: string[] = []
    let context: BrowserContext | null = null
    const contextFor = async (options: OpenOptions): Promise<BrowserContext> => {
      if (context) {
        return context
      }
      context = await browser.newContext({
        viewport: { width: options.width ?? DESKTOP.width, height: options.height ?? DESKTOP.height },
        hasTouch: options.touch ?? false,
        isMobile: options.touch ?? false,
        colorScheme: options.colorScheme ?? 'light',
        serviceWorkers: 'block',
      })
      await recordEvidence(context)
      await backend.install(context, LIVE_URL)
      return context
    }
    const pageOf = async (options: OpenOptions): Promise<Page> => {
      const page = await (await contextFor(options)).newPage()
      page.on('pageerror', (error) => {
        pageErrors.push(`${page.url()}: ${error.stack ?? error.message}`)
      })
      if (options.clock) {
        await page.clock.install()
      }
      if (options.before) {
        await page.addInitScript(options.before)
      }
      const held = options.held
      if (held) {
        await page.route(held.url, async (route) => {
          await held.until
          await route.continue()
        })
      }
      return page
    }
    await provide({
      backend,
      open: async (address, options = {}) => {
        const page = await pageOf(options)
        await page.goto(`${LIVE_URL}${address}`)
        return page
      },
      host: async (markup, options = {}) => {
        const page = await pageOf(options)
        await page.route(`${LIVE_URL}/embedding-page`, async (route) => {
          await route.fulfill({ contentType: 'text/html', body: `<!doctype html><html><body style="margin: 0">${markup}</body></html>` })
        })
        await page.goto(`${LIVE_URL}/embedding-page`)
        return page
      },
      context: () => {
        if (!context) {
          throw new Error('no page is open')
        }
        return context
      },
    })
    const problems = [
      ...backend.problems.map((problem) => {
        return `fake backend: ${problem}`
      }),
      ...pageErrors.map((error) => {
        return `uncaught in the page: ${error}`
      }),
    ]
    const opened = context as BrowserContext | null
    if (opened) {
      await keepEvidence(opened, 'ui', `${task.file.name.replace(/^.*\//, '')} ${task.name}`, task.result?.state === 'fail' || problems.length > 0)
      await opened.close()
    }
    expect(problems, 'the fake backend answered everything and nothing was uncaught in the page').toEqual([])
  },
})

export function results(page: Page) {
  const column = page.getByRole('complementary', { name: 'Verification cases' })
  return {
    column,
    rows: column.getByRole('row'),
    row: (name: string): Locator => {
      return column.getByRole('row', { name: new RegExp(`\\b${name}\\b`) })
    },
    verifyAll: column.getByRole('button', { name: 'Verify all', exact: true }),
    cancel: column.getByRole('button', { name: 'Cancel', exact: true }),
    initialization: column.getByRole('list', { name: 'Initialization steps' }),
    trace: page.getByRole('region', { name: 'Trace' }),
    status: page.getByRole('contentinfo').getByRole('status'),
  }
}

export function toolbar(page: Page) {
  const bar = page.getByRole('banner')
  return {
    bar,
    example: bar.getByRole('button', { name: /^Example: / }),
    library: bar.getByRole('button', { name: /^Library: / }),
    language: (name: string): Locator => {
      return bar.getByRole('group', { name: 'Language' }).getByRole('button', { name, exact: true })
    },
  }
}

export async function sharedLink(page: Page): Promise<URL> {
  await toolbar(page).bar.getByRole('button', { name: 'Share' }).click()
  const link = /https?:\/\/\S+/.exec(await page.getByRole('dialog').innerText())
  if (link === null) {
    throw new Error('the share dialog shows no link')
  }
  return new URL(link[0])
}

// the lines and the margin are the editor's own, without roles
export function editor(page: Page) {
  const area = page.getByRole('region', { name: 'Editor' })
  return {
    area,
    lines: area.locator('.view-lines').first(),
    marks: area.locator('.verdict-glyph'),
    tabs: page.getByRole('tablist', { name: 'Documents' }).getByRole('tab'),
    selectedTab: page.getByRole('tablist', { name: 'Documents' }).getByRole('tab', { selected: true }),
  }
}

// a list item's state is on the first element inside it that has one
// Monaco keeps two empty alerts of its own for the screen reader
export function alerts(page: Page): Locator {
  return page.getByRole('alert').and(page.locator(':not(.monaco-alert)'))
}

export async function statesOf(locator: Locator, prefix: string): Promise<string[]> {
  return locator.evaluateAll((elements: Element[], prefixOfState: string) => {
    return elements.map((element) => {
      const holder = element.matches(`[class*="${prefixOfState}"]`) ? element : element.querySelector(`[class*="${prefixOfState}"]`)
      return [...holder?.classList ?? []].filter((name) => {
        return name.startsWith(prefixOfState) && name !== `${prefixOfState}outdated`
      }).map((name) => {
        return name.slice(prefixOfState.length)
      }).join(' ')
    })
  }, prefix)
}

// the cases are listed once they are found, which in SysML may wait for the worker to start
export async function casesListed(page: Page): Promise<void> {
  const { rows, initialization } = results(page)
  await expect.poll(async () => {
    return await initialization.count() === 0 && await rows.count() > 0
  }, { timeout: 150_000 }).toBe(true)
}

// Firefox and WebKit report a page left while the editor's worker still imports its module as uncaught errors in that page
export async function editorWorkerLoaded(page: Page): Promise<void> {
  await expect.poll(async () => {
    const loaded = await Promise.all(page.workers().map(async (worker) => {
      return worker.evaluate(() => {
        return self.name === 'editorWorkerService' && self.onmessage !== null
      }).catch(() => {
        return false
      })
    }))
    return loaded.includes(true)
  }).toBe(true)
}
