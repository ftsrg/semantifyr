/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { encodeCompressedBase64Url } from '@semantifyr/editor-common'
import type { FrameLocator, Locator, Page } from 'playwright'
import { describe, expect } from 'vitest'

import { EDITOR_MINIMUM, RESULTS_MINIMUM } from '../shells/embed/height'
import { BUILTIN_LIBRARY, BUILTIN_LIBRARY_URI, CAN_LIGHT, LAMP, LAMP_CASES, lineOf, NEVER_LIT, passing } from './fake/defaults'
import { gate, CaseGates } from './gate'
import { LIVE_URL, statesOf, test, type Ui } from './harness'
import { misfits, THEMES, type Bounds, type Theme } from './layout'

function caseList(scope: Page | FrameLocator): Locator {
  return scope.getByRole('list', { name: 'Verification cases' })
}

// the items of the list itself, not those of a trace's steps inside an item
function caseItems(scope: Page | FrameLocator): Locator {
  return caseList(scope).locator('> [role="listitem"]')
}

function modelEditor(scope: Page | FrameLocator): Locator {
  return scope.getByRole('region', { name: 'Editor' })
}

function traceText(page: Page): Locator {
  return page.getByRole('region', { name: /^Trace of / }).getByRole('region', { name: 'Trace text' })
}

function openCase(scope: Page | FrameLocator): Locator {
  return caseList(scope).getByRole('button', { expanded: true })
}

function traceView(page: Page, view: string): Locator {
  return page.getByRole('region', { name: /^Trace of / }).getByRole('group', { name: 'Views of the trace' }).getByRole('button', { name: view, exact: true })
}

function verifyAll(page: Page): Locator {
  return page.getByRole('button', { name: 'Verify all', exact: true })
}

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
    ui.backend.cases = LAMP_CASES
    const page = await ui.host(framing('/language/level-crossing?library=gamma&view=embed', 'width: 760px; height: 600px'))
    const frame = page.frameLocator('iframe')
    await expect.poll(async () => {
      return caseItems(frame).count()
    }).toBe(2)
    expect((await ui.backend.openSession()).query.get('kind')).toBe('embed')

    await frame.getByRole('button', { name: 'Verify all', exact: true }).click()
    await expect.poll(async () => {
      return statesOf(caseItems(frame), 'status-')
    }).toEqual(['failed', 'passed'])
    await expect.poll(async () => {
      return openCase(frame).count()
    }).toBe(1)
    await openCase(frame).click()
    await expect.poll(async () => {
      return frame.getByRole('region', { name: /^Trace of / }).count()
    }).toBe(0)
    await expect.poll(async () => {
      return (await heightsOf(page)).length
    }).toBeGreaterThan(0)
    const before = (await heightsOf(page)).at(-1) ?? 0
    await caseList(frame).getByRole('button', { expanded: false }).first().click()

    await expect.poll(async () => {
      return frame.getByRole('region', { name: /^Trace of / }).getByRole('group', { name: 'Views of the trace' }).count()
    }).toBe(1)
    await expect.poll(async () => {
      return (await heightsOf(page)).at(-1) ?? 0
    }).toBeGreaterThan(before)
    expect(await frame.getByRole('button', { name: 'Portfolios and validation' }).count()).toBe(0)
    expect(await frame.getByRole('tablist').count()).toBe(0)
  })

  test('as edit-only is the editor alone, on a session of its own kind', async ({ ui }) => {
    const page = await ui.host(framing('/language/modeling-and-verification?view=edit-only', 'width: 760px; height: 600px'))
    const frame = page.frameLocator('iframe')

    await expect.poll(async () => {
      return modelEditor(frame).locator('.view-lines').first().innerText()
    }).toContain('LightColor')
    expect((await ui.backend.openSession()).query.get('kind')).toBe('edit-only')
    expect(await frame.getByRole('button', { name: 'Verify all', exact: true }).count()).toBe(0)
  })

  test('goes to a definition in a library, read-only, and back to the model', async ({ ui }) => {
    ui.backend.cases = LAMP_CASES
    ui.backend.answer('feature', (request, stated) => {
      if (request.method !== 'textDocument/definition') {
        return stated()
      }
      const position = { line: lineOf(BUILTIN_LIBRARY, 'annotation Trace'), character: 11 }
      return [{ uri: BUILTIN_LIBRARY_URI, range: { start: position, end: position } }]
    })
    const page = await ui.open('/language/semantic-libraries?view=embed')
    await expect.poll(async () => {
      return caseItems(page).count()
    }).toBe(2)
    const back = page.getByRole('button', { name: 'Back to the model' })

    await modelEditor(page).locator('.view-line', { hasText: 'class Sensor' }).click()
    await page.keyboard.press('F12')
    await expect.poll(async () => {
      return page.getByText('standard.semantifyr, read-only').count()
    }).toBe(1)
    await back.click()

    await expect.poll(async () => {
      return back.count()
    }).toBe(0)
    await expect.poll(async () => {
      return modelEditor(page).locator('.view-line', { hasText: 'class Sensor' }).count()
    }).toBe(1)
  })

  test('with frame=fixed reports no height', async ({ ui }) => {
    const page = await ui.host(framing('/language/level-crossing?library=gamma&view=embed&frame=fixed', 'width: 1100px; height: 500px'))

    await modelShown(page)

    expect(await heightsOf(page)).toEqual([])
  })

  for (const theme of ['dark', 'light'] as const) {
    test(`shows the ${theme} theme its address names, whatever the system prefers, and stores none`, async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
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
  opaqueSurfaces: [
    '.embed',
    '.monaco-editor',
  ],
  uncut: [
    '.strip-bar',
    '.embed-case',
    '.embed-case-verdict',
    '.embed-case-end',
  ],
}

async function embedMisfits(page: Page, theme: Theme, bounds = EMBED): Promise<string[]> {
  return [
    ...await misfits(page, theme, bounds),
    ...await page.evaluate(() => {
      const found: string[] = []
      const embed = document.querySelector('.embed')!.getBoundingClientRect()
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

async function shown(page: Page, target: string | Locator, count = 1): Promise<void> {
  const locator = typeof target === 'string' ? page.locator(target) : target
  await expect.poll(async () => {
    return locator.count()
  }, { message: String(target), timeout: 60_000 }).toBe(count)
}

async function drawn(target: Locator): Promise<void> {
  await expect.poll(async () => {
    return target.count()
  }, { message: String(target), timeout: 60_000 }).toBeGreaterThan(0)
}

async function numberedLines(editor: Locator): Promise<string[]> {
  return editor.evaluate((element) => {
    const top = element.getBoundingClientRect().top
    return [...element.querySelectorAll<HTMLElement>('.margin-view-overlays .line-numbers')].filter((number) => {
      const box = number.getBoundingClientRect()
      return box.height > 0 && box.top >= top
    }).sort((first, second) => {
      return first.getBoundingClientRect().top - second.getBoundingClientRect().top
    }).map((number) => {
      return number.textContent.trim()
    }).filter((number) => {
      return number !== ''
    })
  })
}

// the editor renders only the lines in view, some of them before it measured them
async function lineHeight(editor: Locator): Promise<number> {
  return editor.locator('.view-line').evaluateAll((lines: Element[]) => {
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
      ui.backend.cases = LAMP_CASES
      const discovery = gate()
      const diagnostics = gate()
      const queue = new CaseGates()
      const verification = new CaseGates()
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
      const cases = caseItems(page)
      await drawn(modelEditor(page).locator('.monaco-editor .view-line'))

      await expectEmbedFits(page, theme)
      await verifyAll(page).click()
      discovery.open()
      await expect.poll(async () => {
        return statesOf(cases, 'status-')
      }).toEqual(['queued', 'queued'])
      await shown(page, page.getByRole('button', { name: 'Cancel', exact: true }))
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
      await shown(page, openCase(page))
      await expectEmbedFits(page, theme)
      await traceView(page, 'Witness').click()
      const witness = Object.values(LAMP_CASES[0]!.documents)[0]!
      await expect.poll(async () => {
        return numberedLines(traceText(page))
      }, { message: 'every line of the trace text drawn', timeout: 30_000 }).toEqual(upTo(witness.split('\n').length))
      expect(await traceText(page).evaluate((editor) => {
        return editor.querySelector('.view-lines')!.scrollWidth <= editor.clientWidth
      }), 'the trace text wraps').toBe(true)
      await expectEmbedFits(page, theme)
      for (const [view, content] of [
        ['Steps', page.getByRole('region', { name: /^Trace of / }).getByRole('list', { name: 'Steps' }).getByRole('listitem')],
        ['Calls', page.getByRole('region', { name: /^Trace of / }).getByRole('region', { name: 'Calls' }).or(page.getByRole('region', { name: /^Trace of / }).getByRole('note'))],
      ] as const) {
        await traceView(page, view).click()
        await expect.poll(async () => {
          return content.count()
        }, { message: view }).toBeGreaterThan(0)
        await expectEmbedFits(page, theme)
      }
    })

    test('lays out an address it does not have, and a server that does not answer', async ({ ui }) => {
      const unknown = await ui.open('/language/level-crosing?view=embed', { width: 760, height: 1200, colorScheme: theme })
      await shown(unknown, unknown.getByRole('alert'))
      await shown(unknown, modelEditor(unknown).locator('.monaco-editor'))
      await expectEmbedFits(unknown, theme)
      await unknown.close()
      ui.backend.rest('GET /api/flavors', () => {
        return 'unreachable'
      })

      const unreachable = await ui.open('/sysml/level-crossing?view=embed', { colorScheme: theme })

      await expect.poll(async () => {
        return (await modelEditor(unreachable).innerText()).split('\n').length
      }).toBeGreaterThan(10)
      await shown(unreachable, unreachable.getByRole('list', { name: 'Verification cases' }), 0)
      await expectEmbedFits(unreachable, theme, {
        ...EMBED,
        opaqueSurfaces: [
          '.embed',
        ],
      })
    })

    test('as edit-only is as tall as its text, and opened at lines is as tall as them and scrolled to them', async ({ ui }) => {
      ui.backend.cases = []
      const model = await encodeCompressedBase64Url(LAMP)
      const lines = LAMP.split('\n').length
      const whole = await ui.open(`/language?view=edit-only#model=${model}`, { width: 760, height: 1200, colorScheme: theme })
      await expect.poll(async () => {
        return numberedLines(modelEditor(whole))
      }, { message: 'every line drawn' }).toEqual(upTo(lines))
      const height = await modelEditor(whole).evaluate((editor) => {
        return editor.getBoundingClientRect().height
      })
      expect(height, 'the editor no taller than its text').toBeLessThan((lines + 3) * await lineHeight(modelEditor(whole)))
      await expectEmbedFits(whole, theme)
      await whole.close()

      const at = await ui.open(`/language?view=embed&lines=7-10#model=${model}`, { colorScheme: theme })

      await expect.poll(async () => {
        return numberedLines(modelEditor(at))
      }, { message: 'the editor scrolled to the lines' }).toEqual(['7', '8', '9', '10'])
      expect(await modelEditor(at).evaluate((editor) => {
        return Math.round(editor.getBoundingClientRect().height)
      }), 'the editor as tall as the lines').toBe(Math.round(4 * await lineHeight(modelEditor(at))))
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

async function frameMisfits(page: Page, theme: Theme, frame: Frame): Promise<string[]> {
  return [
    ...await misfits(page, theme, EMBED),
    ...await page.evaluate((beside) => {
      const found: string[] = []
      const root = document.documentElement
      if (root.scrollHeight > window.innerHeight) {
        found.push(`the document scrolls by ${root.scrollHeight - window.innerHeight} px`)
      }
      const embed = document.querySelector('.embed')!.getBoundingClientRect()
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
      const title = inFrame('.embed-trace-title')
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
  await shown(page, caseItems(page), ui.backend.cases.length)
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
        ui.backend.cases = LAMP_CASES
        const verification = new CaseGates()
        ui.backend.answer('verify', verification.verify)
        const page = await framed(ui, theme, frame)
        const cases = caseItems(page)

        await expectFrameFits(page, theme, frame)
        await verifyAll(page).click()
        await expect.poll(async () => {
          return statesOf(cases, 'status-')
        }).toContain('running')
        await expectFrameFits(page, theme, frame)
        verification.open(NEVER_LIT, CAN_LIGHT)
        await shown(page, openCase(page))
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

      await verifyAll(page).click()

      await shown(page, openCase(page))
      expect(await caseList(page).evaluate((list) => {
        return list.scrollHeight > list.clientHeight
      }), 'the case lines scroll').toBe(true)
      await expectFrameFits(page, theme, SLIDE)
    })

    test('keeps the status of a lost connection and of a finished run in two lines of a zoomed slide, the case names and the trace text whole', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const page = await framed(ui, theme, ZOOMED_SLIDE)
      const statusLines = async (): Promise<number> => {
        return page.getByRole('status').evaluate((status) => {
          const text = status.querySelector('span') ?? status
          return text.getBoundingClientRect().height / parseFloat(getComputedStyle(text).lineHeight)
        })
      }
      await verifyAll(page).click()
      await shown(page, openCase(page))

      await expect.poll(statusLines, { message: 'the lines of the status of a finished run' }).toBeLessThanOrEqual(2)
      await traceView(page, 'Witness').click()
      await drawn(traceText(page).locator('.view-line'))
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

      await shown(page, page.getByRole('status').getByRole('button'))
      expect(await statusLines(), 'the lines of the status of a lost connection').toBeLessThanOrEqual(2)
      expect(await page.getByRole('status').getByRole('button').evaluate((link) => {
        return link.scrollWidth <= link.clientWidth + 1
      }), 'the reconnect link whole').toBe(true)
      await expectFrameFits(page, theme, ZOOMED_SLIDE)
    })

    test('splits a slide where the splitter is dropped, within the minimums, evenly on a double click and by the arrow keys', async ({ ui }) => {
      ui.backend.cases = LAMP_CASES
      const page = await framed(ui, theme, SLIDE)
      await verifyAll(page).click()
      await shown(page, openCase(page))
      const splitter = page.getByRole('separator')
      const columns = async (): Promise<{ editor: number, results: number }> => {
        return {
          editor: Math.round((await modelEditor(page).boundingBox())!.width),
          results: Math.round((await page.getByRole('region', { name: 'Results' }).boundingBox())!.width),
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

      expect(Math.abs(dropped.editor - 700), 'the editor ends at the drop').toBeLessThanOrEqual(5)
      expect(widest.editor, 'the editor keeps its minimum').toBeGreaterThanOrEqual(EDITOR_MINIMUM - 1)
      expect(widest.editor).toBeLessThanOrEqual(EDITOR_MINIMUM + 2)
      expect(narrowest.results, 'the results keep their minimum').toBeGreaterThanOrEqual(RESULTS_MINIMUM - 1)
      expect(narrowest.results).toBeLessThanOrEqual(RESULTS_MINIMUM + 2)
      await expect.poll(async () => {
        return (await columns()).results - even.results
      }, { message: 'the left arrow widens the results' }).toBe(16)
      await expectFrameFits(page, theme, SLIDE)
    })

    test('as edit-only fills a slide with its editor', async ({ ui }) => {
      const page = await ui.open('/language/modeling-and-verification?view=edit-only&frame=fixed', { width: SLIDE.width, height: SLIDE.height, colorScheme: theme })

      await shown(page, modelEditor(page).locator('.monaco-editor'))
      await shown(page, verifyAll(page), 0)
      await expect.poll(async () => {
        return modelEditor(page).evaluate((editor) => {
          return editor.getBoundingClientRect().height
        })
      }, { message: 'the editor fills the frame, not its text' }).toBeGreaterThan(SLIDE.height - 10)
      await expectFrameFits(page, theme, SLIDE)
    })
  })
}
