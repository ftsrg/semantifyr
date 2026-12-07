/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { ExampleLanguage } from '../components/LiveEmbed';

export const PAGE_MODEL_ALIASES = [
  '@oxsts-lesson-stages',
  '@oxsts-examples',
] as const;

export type PageModelAlias = typeof PAGE_MODEL_ALIASES[number];

export interface PageModelSource {
  language: ExampleLanguage;
  file: string;
  example?: string;
}

export function pageModelSources(
  pages: readonly string[],
  servedExamples: { models: readonly { file: string }[] },
  folderOf: (alias: PageModelAlias) => string,
): Record<string, PageModelSource> {
  const imported = new Set(pages.flatMap((page) => {
    return [...page.matchAll(/(?<=from ')@[a-z-]+\/[a-z0-9-]+(?=')/g)].map((match) => {
      return match[0];
    });
  }));
  return Object.fromEntries(PAGE_MODEL_ALIASES.flatMap((alias) => {
    return [...imported].filter((address) => {
      return address.startsWith(`${alias}/`);
    }).map((address): [string, PageModelSource] => {
      const name = address.slice(alias.length + 1);
      const served = alias === '@oxsts-examples' && servedExamples.models.some((model) => {
        return model.file === `${name}.semantifyr`;
      });
      return [address.slice(1), { language: 'oxsts', file: `${folderOf(alias)}/${name}.semantifyr`, ...(served ? { example: name } : {}) }];
    });
  }));
}
