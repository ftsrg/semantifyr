/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { encodeCompressedBase64Url } from '@semantifyr/editor-common'
import type { Page } from 'playwright'
import { describe, expect } from 'vitest'

import { CAN_LIGHT, LAMP, LAMP_CASES, lineOf, NEVER_LIT, passing } from './fake/defaults'
import { gate, Held } from './gate'
import { LIVE_URL, statesOf, test, type Ui } from './harness'
import { misfits, THEMES, type Bounds, type Theme } from './layout'

function framing(address: string, style: string): string {
  return `
    <iframe src="${LIVE_URL}${address}" style="border: 0; ${style}"></iframe>
    <script>
      window.heights = []
      window.shown = false
      window.addEventListener('message', (event) => {
        if (event.data && event.data.type === 'semantifyr-live:height') {
          window.heights.push(event.data.height)
        }
        if (event.data && event.data.type === 'semantifyr-live:shown') {
          window.shown = true
        }
      })
    </script>
  `
}

// a frame that reports its height reports its first one before it says its model shows
async function modelShown(page: Page): Promise<void> {
  await expect.poll(async () => {
    return page.evaluate(() => {
      return (window as unknown as { shown: boolean }).shown
    })
  }).toBe(true)
}

async function heightsOf(page: Page): Promise<number[]> {
  return page.evaluate(() => {
    return (window as unknown as { heights: number[] }).heights
  })
}

describe('the verifying embed', () => {
  test('verifies its cases, opens the first trace by itself, opens a trace of a case below it and tells the page the height it grows to', async ({ ui }) => {
    const page = await ui.host(framing('/language/level-crossing?library=gamma&view=embed', 'width: 760px; height: 600px'))
    const frame = page.frameLocator('iframe')
    const cases = frame.locator('.embed-case')
    await expect.poll(async () => {
      return cases.count()
    }).toBe(2)
    expect((await ui.backend.openSession()).query.get('kind')).toBe('embed')

    await frame.getByRole('button', { name: 'Verify all', exact: true }).click()
    await expect.poll(async () => {
      return statesOf(cases, 'status-')
    }).toEqual(['failed', 'passed'])
    const opened = frame.locator('.embed-case.is-open')
    await expect.poll(async () => {
      return opened.count()
    }).toBe(1)
    await opened.click()
    await expect.poll(async () => {
      return frame.locator('.embed-trace').count()
    }).toBe(0)
    await expect.poll(async () => {
      return (await heightsOf(page)).length
    }).toBeGreaterThan(0)
    const before = (await heightsOf(page)).at(-1) ?? 0
    await frame.locator('.embed-case.has-trace').first().click()

    await expect.poll(async () => {
      return frame.locator('.embed-trace .case-trace').count()
    }).toBe(1)
    await expect.poll(async () => {
      return (await heightsOf(page)).at(-1) ?? 0
    }).toBeGreaterThan(before)
    expect(await frame.locator('.settings-popover, [aria-label="Portfolios and validation"], .tabs').count()).toBe(0)
  })

  test('as edit-only is the editor alone, on a session of its own kind', async ({ ui }) => {
    const page = await ui.host(framing('/language/modeling-and-verification?view=edit-only', 'width: 760px; height: 600px'))
    const frame = page.frameLocator('iframe')

    await expect.poll(async () => {
      return frame.locator('section.editor .view-lines, .embed-editor .view-lines').first().innerText()
    }).toContain('LightColor')
    expect((await ui.backend.openSession()).query.get('kind')).toBe('edit-only')
    expect(await frame.locator('.embed-strip').count()).toBe(0)
  })

  test('with frame=fixed reports no height', async ({ ui }) => {
    const page = await ui.host(framing('/language/level-crossing?library=gamma&view=embed&frame=fixed', 'width: 1100px; height: 500px'))

    await modelShown(page)

    expect(await heightsOf(page)).toEqual([])
  })

  for (const theme of ['dark', 'light'] as const) {
    test(`shows the ${theme} theme its address names, whatever the system prefers, and stores none`, async ({ ui }) => {
      const page = await ui.host(framing(`/language/modeling-and-verification?view=embed&theme=${theme}`, 'width: 760px; height: 600px'))
      await page.emulateMedia({ colorScheme: theme === 'dark' ? 'light' : 'dark' })
      const frame = page.frames().find((candidate) => {
        return candidate.url().includes('view=embed')
      })

      await expect.poll(async () => {
        return frame?.evaluate(() => {
          return document.documentElement.dataset.theme
        })
      }).toBe(theme)
      expect(await frame?.evaluate(() => {
        return window.localStorage.getItem('semantifyr-live-color-mode')
      })).toBeNull()
    })
  }
})

const LEVEL_CROSSING = '/language/level-crossing?library=gamma'

const EMBED: Bounds = {
  surfaces: [
    '[data-testid=embed-shell]',
    '.monaco-editor',
  ],
  whole: [
    '.strip-bar',
    '.embed-case',
    '.embed-case-verdict',
    '.embed-case-end',
  ],
}

// the embed is the width of its frame, opaque on a page that shows around it
async function embedMisfits(page: Page, theme: Theme, bounds = EMBED): Promise<string[]> {
  return [
    ...await misfits(page, theme, bounds),
    ...await page.evaluate(() => {
      const found: string[] = []
      const embed = document.querySelector('[data-testid=embed-shell]')!.getBoundingClientRect()
      if (embed.right > window.innerWidth + 0.5) {
        found.push(`the embed ends at ${embed.right} in ${window.innerWidth}`)
      }
      if (getComputedStyle(document.body).backgroundColor !== 'rgba(0, 0, 0, 0)') {
        found.push('the page does not show around the embed')
      }
      return found
    }),
  ]
}

async function expectEmbedFits(page: Page, theme: Theme, bounds = EMBED): Promise<void> {
  expect(await embedMisfits(page, theme, bounds)).toEqual([])
}

async function shown(page: Page, selector: string, count = 1): Promise<void> {
  await expect.poll(async () => {
    return page.locator(selector).count()
  }, { message: selector, timeout: 60_000 }).toBe(count)
}

async function drawn(page: Page, selector: string): Promise<void> {
  await expect.poll(async () => {
    return page.locator(selector).count()
  }, { message: selector, timeout: 60_000 }).toBeGreaterThan(0)
}

// the numbers of the lines an editor draws, top to bottom
async function numberedLines(page: Page, editor: string): Promise<string[]> {
  return page.evaluate((selector) => {
    const top = document.querySelector(selector)!.getBoundingClientRect().top
    return [...document.querySelectorAll<HTMLElement>(`${selector} .margin-view-overlays .line-numbers`)].filter((number) => {
      const box = number.getBoundingClientRect()
      return box.height > 0 && box.top >= top
    }).sort((first, second) => {
      return first.getBoundingClientRect().top - second.getBoundingClientRect().top
    }).map((number) => {
      return number.textContent.trim()
    }).filter((number) => {
      return number !== ''
    })
  }, editor)
}

// the editor renders only the lines in view, some of them before it measured them
async function lineHeight(page: Page, editor: string): Promise<number> {
  return page.locator(`${editor} .view-line`).evaluateAll((lines: Element[]) => {
    return Math.max(...lines.map((line) => {
      return line.getBoundingClientRect().height
    }))
  })
}

function upTo(count: number): string[] {
  return Array.from({ length: count }, (_, index) => {
    return String(index + 1)
  })
}

for (const theme of THEMES) {
  describe(`the embed's layout in the ${theme} theme`, () => {
    test('lays out a run, from cases waiting for the language server to its trace\'s views', async ({ ui }) => {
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
      const page = await ui.open(`${LEVEL_CROSSING}&view=embed`, { width: 760, height: 1200, colorScheme: theme })
      const cases = page.locator('.embed-case')
      await drawn(page, '.embed-editor .monaco-editor .view-line')

      await expectEmbedFits(page, theme)
      await page.locator('.strip-bar .button-primary').click()
      discovery.open()
      await shown(page, '.embed-case.status-queued', 2)
      await shown(page, '.strip-bar .button-cancel')
      await expectEmbedFits(page, theme)
      diagnostics.open()
      await expect.poll(() => {
        return queue.started.length
      }).toBe(2)
      await expectEmbedFits(page, theme)
      queue.open(NEVER_LIT)
      await expect.poll(async () => {
        return statesOf(cases, 'status-')
      }).toEqual(['running', 'queued'])
      await expectEmbedFits(page, theme)
      queue.open(CAN_LIGHT)
      ui.backend.answer('queue', () => {})
      verification.open(NEVER_LIT, CAN_LIGHT)
      await expect.poll(async () => {
        return statesOf(cases, 'status-')
      }).toEqual(['failed', 'passed'])
      await shown(page, '.embed-case.is-open')
      await expectEmbedFits(page, theme)
      await page.locator('.embed-trace .trace-views [data-view=witness]').click()
      const witness = Object.values(LAMP_CASES[0]!.documents)[0]!
      await expect.poll(async () => {
        return numberedLines(page, '.embed-trace .trace-editor')
      }, { message: 'every line of the trace text drawn', timeout: 30_000 }).toEqual(upTo(witness.split('\n').length))
      expect(await page.locator('.embed-trace .trace-editor').evaluate((editor) => {
        return editor.querySelector('.view-lines')!.scrollWidth <= editor.clientWidth
      }), 'the trace text wraps').toBe(true)
      await expectEmbedFits(page, theme)
      for (const [view, content] of [
        ['steps', '.embed-trace [data-testid=trace-steps] .step'],
        ['calls', '.embed-trace [data-testid=trace-calls], .embed-trace [data-testid=trace-no-calls]'],
      ] as const) {
        await page.locator(`.embed-trace .trace-views [data-view=${view}]`).click()
        await expect.poll(async () => {
          return page.locator(content).count()
        }, { message: content }).toBeGreaterThan(0)
        await expectEmbedFits(page, theme)
      }
    })

    test('lays out an address it does not have, and a server that does not answer', async ({ ui }) => {
      const unknown = await ui.open('/language/level-crosing?view=embed', { width: 760, height: 1200, colorScheme: theme })
      await shown(unknown, '.embed-address-error')
      await shown(unknown, '.embed-editor .monaco-editor')
      await expectEmbedFits(unknown, theme)
      await unknown.close()
      ui.backend.rest('GET /api/flavors', () => {
        return 'unreachable'
      })

      const unreachable = await ui.open('/sysml/level-crossing?view=embed', { colorScheme: theme })

      await shown(unreachable, '.embed-initializing')
      await expect.poll(async () => {
        return unreachable.locator('.embed-editor .code-line').count()
      }).toBeGreaterThan(10)
      await expectEmbedFits(unreachable, theme, {
        ...EMBED,
        surfaces: [
          '[data-testid=embed-shell]',
        ],
      })
    })

    test('as edit-only is as tall as its text, and opened at lines is as tall as them and scrolled to them', async ({ ui }) => {
      ui.backend.cases = []
      const model = await encodeCompressedBase64Url(LAMP)
      const lines = LAMP.split('\n').length
      const whole = await ui.open(`/language?view=edit-only#model=${model}`, { width: 760, height: 1200, colorScheme: theme })
      await expect.poll(async () => {
        return numberedLines(whole, '.embed-editor')
      }, { message: 'every line drawn' }).toEqual(upTo(lines))
      const height = await whole.locator('.embed-editor').evaluate((editor) => {
        return editor.getBoundingClientRect().height
      })
      expect(height, 'the editor no taller than its text').toBeLessThan((lines + 3) * await lineHeight(whole, '.embed-editor'))
      await expectEmbedFits(whole, theme)
      await whole.close()

      const at = await ui.open(`/language?view=embed&lines=7-10#model=${model}`, { colorScheme: theme })

      await expect.poll(async () => {
        return numberedLines(at, '.embed-editor')
      }, { message: 'the editor scrolled to the lines' }).toEqual(['7', '8', '9', '10'])
      expect(await at.locator('.embed-editor').evaluate((editor) => {
        return Math.round(editor.getBoundingClientRect().height)
      }), 'the editor as tall as the lines').toBe(Math.round(4 * await lineHeight(at, '.embed-editor')))
      await expectEmbedFits(at, theme)
    })
  })
}

interface Frame {
  name: string
  width: number
  height: number
  beside: boolean
}

const SLIDE: Frame = { name: 'a slide', width: 1137, height: 494, beside: true }
const ZOOMED_SLIDE: Frame = { name: 'a zoomed slide', width: 850, height: 590, beside: true }
const NARROW: Frame = { name: 'a narrow frame', width: 420, height: 600, beside: false }

// the embed fills the frame and never grows: the document does not scroll, the open trace and the model show inside it, beside each other or below
async function frameMisfits(page: Page, theme: Theme, frame: Frame): Promise<string[]> {
  return [
    ...await misfits(page, theme, EMBED),
    ...await page.evaluate((beside) => {
      const found: string[] = []
      const root = document.documentElement
      if (root.scrollHeight > window.innerHeight) {
        found.push(`the document scrolls by ${root.scrollHeight - window.innerHeight} px`)
      }
      const embed = document.querySelector('[data-testid=embed-shell]')!.getBoundingClientRect()
      if (Math.round(embed.height) !== window.innerHeight) {
        found.push(`the embed is ${embed.height} px in a frame of ${window.innerHeight} px`)
      }
      const inFrame = (selector: string): DOMRect | null => {
        const element = document.querySelector(selector)
        if (element === null) {
          return null
        }
        const box = element.getBoundingClientRect()
        if (box.height <= 0 || box.top < 0 || box.left < 0 || box.bottom > window.innerHeight + 0.5 || box.right > window.innerWidth + 0.5) {
          found.push(`${selector} is not inside the frame`)
        }
        return box
      }
      const editor = inFrame('.embed-editor')
      const title = inFrame('.embed-trace [data-testid=trace-title]')
      const trace = document.querySelector('.embed-trace')?.getBoundingClientRect()
      if (editor === null || title === null || trace === undefined) {
        return found
      }
      if (beside) {
        if (trace.left < editor.right - 1) {
          found.push('the trace is not beside the model')
        }
        if (editor.height < window.innerHeight - 10) {
          found.push(`the model is ${editor.height} px of ${window.innerHeight} px`)
        }
      } else {
        if (trace.top < editor.bottom - 1) {
          found.push('the trace is not below the model')
        }
        if (editor.height < 220) {
          found.push(`the model is ${editor.height} px, under its minimum`)
        }
        if (title.top > window.innerHeight - 60) {
          found.push('the trace starts outside the frame')
        }
      }
      return found
    }, frame.beside),
  ]
}

async function expectFrameFits(page: Page, theme: Theme, frame: Frame): Promise<void> {
  expect(await frameMisfits(page, theme, frame)).toEqual([])
}

async function framed(ui: Ui, theme: Theme, frame: Frame): Promise<Page> {
  const page = await ui.open(`${LEVEL_CROSSING}&view=embed&frame=fixed`, { width: frame.width, height: frame.height, colorScheme: theme })
  await shown(page, '.embed-case', ui.backend.cases.length)
  return page
}

for (const theme of THEMES) {
  describe(`the embed in a fixed frame in the ${theme} theme`, () => {
    for (const frame of [
      SLIDE,
      ZOOMED_SLIDE,
      NARROW,
    ]) {
      test(`fills ${frame.name} of ${frame.width} by ${frame.height} at rest, running and with its trace open`, async ({ ui }) => {
        const verification = new Held()
        ui.backend.answer('verify', verification.verify)
        const page = await framed(ui, theme, frame)
        const cases = page.locator('.embed-case')

        await expectFrameFits(page, theme, frame)
        await page.locator('.strip-bar .button-primary').click()
        await expect.poll(async () => {
          return statesOf(cases, 'status-')
        }).toContain('running')
        await expectFrameFits(page, theme, frame)
        verification.open(NEVER_LIT, CAN_LIGHT)
        await shown(page, '.embed-case.is-open')
        await expectFrameFits(page, theme, frame)
      })
    }

    test('scrolls many case lines inside a slide, the trace and the model still in it', async ({ ui }) => {
      ui.backend.cases = [
        ...LAMP_CASES,
        ...Array.from({ length: 8 }, (_, index) => {
          return passing(`lamp::SafetyRequirement${index + 1}`, lineOf(LAMP, 'class Lamp {'))
        }),
      ]
      const page = await framed(ui, theme, SLIDE)

      await page.locator('.strip-bar .button-primary').click()

      await shown(page, '.embed-case.is-open')
      expect(await page.locator('.embed-cases').evaluate((list) => {
        return list.scrollHeight > list.clientHeight
      }), 'the case lines scroll').toBe(true)
      await expectFrameFits(page, theme, SLIDE)
    })

    test('keeps the status of a lost connection and of a finished run in two lines of a zoomed slide, the case names and the trace text whole', async ({ ui }) => {
      const page = await framed(ui, theme, ZOOMED_SLIDE)
      const statusLines = async (): Promise<number> => {
        return page.getByTestId('status-message').evaluate((status) => {
          const text = status.querySelector('span') ?? status
          return text.getBoundingClientRect().height / parseFloat(getComputedStyle(text).lineHeight)
        })
      }
      await page.locator('.strip-bar .button-primary').click()
      await shown(page, '.embed-case.is-open')

      await expect.poll(statusLines, { message: 'the lines of the status of a finished run' }).toBeLessThanOrEqual(2)
      await page.locator('.embed-trace .trace-views [data-view=witness]').click()
      await drawn(page, '.embed-trace .trace-editor:not(.is-loading) .view-line')
      expect(await page.evaluate(() => {
        const editor = document.querySelector('.embed-trace .trace-editor')!.getBoundingClientRect()
        return [
          ...[...document.querySelectorAll<HTMLElement>('.embed-case .case-name')].filter((name) => {
            return name.scrollWidth > name.clientWidth + 1
          }).map((name) => {
            return `the case name ${name.innerText} is cut`
          }),
          ...[...document.querySelectorAll<HTMLElement>('.embed-trace .trace-editor .view-line > span')].filter((span) => {
            return span.getBoundingClientRect().right > editor.right + 1
          }).map((span) => {
            return `the trace line ${span.innerText} runs past the editor`
          }),
        ]
      })).toEqual([])
      await expectFrameFits(page, theme, ZOOMED_SLIDE)
      ui.backend.connect = () => {
        return 'silent'
      }

      ui.backend.session().close(1011, 'Internal error')

      await shown(page, '[data-testid=status-message] .button-link')
      expect(await statusLines(), 'the lines of the status of a lost connection').toBeLessThanOrEqual(2)
      expect(await page.locator('[data-testid=status-message] .button-link').evaluate((link) => {
        return link.scrollWidth <= link.clientWidth + 1
      }), 'the reconnect link whole').toBe(true)
      await expectFrameFits(page, theme, ZOOMED_SLIDE)
    })

    test('splits a slide where the splitter is dropped, within the minimums, evenly on a double click and by the arrow keys', async ({ ui }) => {
      const page = await framed(ui, theme, SLIDE)
      await page.locator('.strip-bar .button-primary').click()
      await shown(page, '.embed-case.is-open')
      const splitter = page.locator('.embed > .splitter')
      const columns = async (): Promise<{ editor: number, results: number }> => {
        return {
          editor: Math.round((await page.locator('.embed-editor').boundingBox())!.width),
          results: Math.round((await page.locator('.embed-strip').boundingBox())!.width),
        }
      }
      const drag = async (toX: number): Promise<{ editor: number, results: number }> => {
        const box = (await splitter.boundingBox())!
        const y = SLIDE.height / 2
        await page.mouse.move(box.x + box.width / 2, y)
        await page.mouse.down()
        await page.mouse.move(toX, y, { steps: 4 })
        await page.mouse.up()
        return columns()
      }

      const dropped = await drag(700)
      const widest = await drag(50)
      const narrowest = await drag(1130)
      await splitter.dblclick()
      await expect.poll(async () => {
        const { editor, results } = await columns()
        return Math.abs(editor - results)
      }, { message: 'a double click splits evenly' }).toBeLessThanOrEqual(2)
      const even = await columns()
      await splitter.focus()
      await page.keyboard.press('ArrowLeft')

      expect(await splitter.getAttribute('role')).toBe('separator')
      expect(Math.abs(dropped.editor - 700), 'the editor ends at the drop').toBeLessThanOrEqual(5)
      expect(widest.editor, 'the editor keeps its minimum').toBeGreaterThanOrEqual(279)
      expect(widest.editor).toBeLessThanOrEqual(282)
      expect(narrowest.results, 'the results keep their minimum').toBeGreaterThanOrEqual(319)
      expect(narrowest.results).toBeLessThanOrEqual(322)
      await expect.poll(async () => {
        return (await columns()).results - even.results
      }, { message: 'the left arrow widens the results' }).toBe(16)
      await expectFrameFits(page, theme, SLIDE)
    })

    test('as edit-only fills a slide with its editor', async ({ ui }) => {
      const page = await ui.open('/language/modeling-and-verification?view=edit-only&frame=fixed', { width: SLIDE.width, height: SLIDE.height, colorScheme: theme })

      await shown(page, '.embed-editor .monaco-editor')
      await shown(page, '.embed-strip', 0)
      await expect.poll(async () => {
        return page.locator('.embed-editor').evaluate((editor) => {
          return editor.getBoundingClientRect().height
        })
      }, { message: 'the editor fills the frame, not its text' }).toBeGreaterThan(SLIDE.height - 10)
      await expectFrameFits(page, theme, SLIDE)
    })
  })
}
