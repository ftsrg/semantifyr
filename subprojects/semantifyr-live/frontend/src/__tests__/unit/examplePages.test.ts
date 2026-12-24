/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'

import { liveExampleUrl } from '@semantifyr/editor-common'
import { describe, expect, it } from 'vitest'

import { examplePages } from '../../examplePages'
import { servedExamples } from '../../servedExamples'

const TEMPLATE = readFileSync(resolve(import.meta.dirname, '../../../index.html'), 'utf-8')

interface Head {
  title: string
  descriptions: string[]
}

function headOf(source: string): Head {
  const page = new DOMParser().parseFromString(source, 'text/html')
  const contents = (selector: string): string[] => {
    return [...page.head.querySelectorAll(selector)].map((meta) => {
      return meta.getAttribute('content') ?? ''
    })
  }
  const descriptions = contents('meta[name="description"], meta[property="og:description"]')
  return {
    title: page.title,
    descriptions,
  }
}

describe('an example\'s page', () => {
  const pages = examplePages(TEMPLATE)

  it('is written for every served example at its address', () => {
    expect(pages.map((page) => {
      return page.fileName
    })).toEqual(Object.entries(servedExamples).flatMap(([language, examples]) => {
      return examples.map((example) => {
        return `${new URL(liveExampleUrl('https://live.example/', language, example.id)).pathname.slice(1)}/index.html`
      })
    }))
  })

  it('names its served example\'s label and description in its head', () => {
    const entries = Object.values(servedExamples).flat()
    pages.forEach((page, index) => {
      const example = entries[index]!
      const head = headOf(page.source)
      expect(head.title).toContain(example.label)
      expect(head.descriptions).toHaveLength(2)
      for (const description of head.descriptions) {
        expect(description).toContain(example.label)
        expect(description).toContain(example.description ?? '')
      }
    })
  })
})
