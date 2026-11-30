/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { addressNameOf } from '@semantifyr/editor-common'

import { servedExamples } from './servedExamples'
import { exampleDescription, exampleTitle, LANGUAGES } from './texts'

export interface ExamplePage {
  fileName: string
  source: string
}

function escapeHtml(text: string): string {
  return text.replaceAll('&', '&amp;').replaceAll('"', '&quot;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
}

export function withHead(html: string, title: string, description: string): string {
  return html.replaceAll('%LIVE_TITLE%', escapeHtml(title)).replaceAll('%LIVE_DESCRIPTION%', escapeHtml(description))
}

// a preview of a shared link reads the page's head without running it, so each example's address gets a page whose head names the model
export function examplePages(template: string): ExamplePage[] {
  return Object.entries(servedExamples).flatMap(([language, examples]) => {
    const name = LANGUAGES[language]?.name ?? language
    return examples.map((example) => {
      return {
        fileName: `${addressNameOf(language)}/${example.id}/index.html`,
        source: withHead(template, exampleTitle(example.label, name), exampleDescription(example.label, name, example.description ?? null)),
      }
    })
  })
}
