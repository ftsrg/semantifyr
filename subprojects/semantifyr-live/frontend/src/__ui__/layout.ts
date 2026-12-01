/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { Frame, Page } from 'playwright'
import { expect } from 'vitest'

export type Theme = 'light' | 'dark'

export interface Bounds {
  // elements that lie wholly inside the viewport
  inView?: readonly string[]
  // elements whose content is not cut
  whole?: readonly string[]
}

// what does not fit once the page stopped moving: the document scrolling sideways, an element outside the viewport, a cut text
export async function misfits(page: Page | Frame, bounds: Bounds = {}): Promise<string[]> {
  await expect.poll(async () => {
    return page.evaluate(() => {
      return document.getAnimations().filter((animation) => {
        return animation.playState === 'running' && animation.effect?.getComputedTiming().endTime !== Infinity
      }).length
    })
  }, { message: 'animations still moving' }).toBe(0)
  return page.evaluate(({ inView, whole }) => {
    const found: string[] = []
    const root = document.documentElement
    if (root.scrollWidth > root.clientWidth) {
      found.push(`the page scrolls sideways by ${root.scrollWidth - root.clientWidth} px`)
    }
    for (const selector of inView) {
      const elements = [...document.querySelectorAll(selector)]
      if (elements.length === 0) {
        found.push(`no ${selector}`)
      }
      for (const element of elements) {
        const box = element.getBoundingClientRect()
        if (box.left < -0.5 || box.top < -0.5 || box.right > window.innerWidth + 0.5 || box.bottom > window.innerHeight + 0.5) {
          found.push(`${selector} at ${Math.round(box.left)},${Math.round(box.top)} to ${Math.round(box.right)},${Math.round(box.bottom)} leaves the viewport of ${window.innerWidth} by ${window.innerHeight}`)
        }
      }
    }
    for (const selector of whole) {
      for (const element of document.querySelectorAll(selector)) {
        if (element.scrollWidth > element.clientWidth + 1) {
          found.push(`${selector} "${(element as HTMLElement).innerText}" is cut, ${element.scrollWidth} px in ${element.clientWidth} px`)
        }
      }
    }
    return found
  }, { inView: bounds.inView ?? [], whole: bounds.whole ?? [] })
}

export async function expectFits(page: Page | Frame, bounds: Bounds = {}): Promise<void> {
  expect(await misfits(page, bounds)).toEqual([])
}

// each surface is drawn opaque, dark in the dark theme and light in the light one
export async function expectTheme(page: Page | Frame, theme: Theme, surfaces: readonly string[]): Promise<void> {
  const shades = await page.evaluate((selectors) => {
    return selectors.map((selector) => {
      const element = document.querySelector(selector)
      if (element === null) {
        return `no ${selector}`
      }
      const [red = 0, green = 0, blue = 0, alpha = 1] = (getComputedStyle(element).backgroundColor.match(/[\d.]+/g) ?? []).map(Number)
      return alpha < 1 ? `${selector} is not opaque` : (0.2126 * red + 0.7152 * green + 0.0722 * blue) / 255
    })
  }, surfaces)
  const wrong = shades.filter((shade) => {
    return typeof shade === 'string' || (theme === 'dark' ? shade > 0.25 : shade < 0.75)
  }).map((shade) => {
    return String(shade)
  })
  expect(wrong, `the ${theme} theme over ${surfaces.join(', ')}: ${shades.join(', ')}`).toEqual([])
}
