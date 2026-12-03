/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { FlavorInfo } from './lib/api/types';
import { libraryOf, presentationOf } from './lib/language/presentation';
import { OXSTS_EXTENSION } from './lib/workspace/files';
import { SYSML_FLAVOR_INFO } from './lib/session/sysmlBridge';
import { servedExamples, type ExampleLanguage, type ServedExample } from './servedExamples';
import { BLANK_MODEL, compiledDescription, compiledLabel } from './texts';

const importedExamples = import.meta.glob('/build/imported/snippets/{sysml,gamma,oxsts}/*', {
  query: '?raw',
  import: 'default',
  eager: true,
});

export interface LiveExample {
  id: string;
  label: string;
  description: string | null;
  code: string;
  // null for a blank model
  served: ServedExample | null;
}

export interface LiveFlavor extends FlavorInfo {
  examples: LiveExample[];
}

function importedText(files: Record<string, unknown>, path: string): string | null {
  const text = files[path];
  return typeof text === 'string' ? text : null;
}

function isExampleLanguage(languageId: string): languageId is ExampleLanguage {
  return languageId in servedExamples;
}

function sourceExamples(language: ExampleLanguage): LiveExample[] {
  return servedExamples[language].flatMap((served) => {
    const code = importedText(importedExamples, `/build/imported/snippets/${language}/${served.file}`);
    return code === null ? [] : [{ id: served.id, label: served.label, description: served.description ?? null, code, served }];
  });
}

// a library's examples are the compiled OXSTS of the examples live's menu lists for the library's language
function compiledExamples(language: ExampleLanguage): LiveExample[] {
  return servedExamples[language].filter((served) => {
    return served.hidden !== true;
  }).flatMap((served) => {
    const name = served.file;
    const code = importedText(importedExamples, `/build/imported/snippets/${language}/${name.slice(0, name.lastIndexOf('.'))}${OXSTS_EXTENSION}`);
    return code === null ? [] : [{ id: served.id, label: compiledLabel(served.label, presentationOf(language).name), description: compiledDescription(presentationOf(language).name), code, served }];
  });
}

function blank(code = ''): LiveExample {
  return { id: 'blank', label: BLANK_MODEL, description: null, code, served: null };
}

export function bundledExamplesOf(languageId: string, library: string | null): LiveExample[] {
  if (library !== null) {
    return [
      ...isExampleLanguage(library) ? compiledExamples(library) : [],
      blank(),
    ];
  }
  return [
    ...isExampleLanguage(languageId) ? sourceExamples(languageId) : [],
    blank(languageId === 'gamma' ? 'package model\n' : ''),
  ];
}

// the examples live's menu lists: a hidden example is opened by its address alone, and the blank model has a place of its own
export function listedExamples(flavor: { examples: readonly LiveExample[] }): LiveExample[] {
  return flavor.examples.filter((example) => {
    return example.served !== null && example.served.hidden !== true;
  });
}

export function defaultExampleOf(flavor: { examples: readonly LiveExample[] }): LiveExample | undefined {
  return listedExamples(flavor)[0] ?? flavor.examples[0];
}

function withExamples(info: FlavorInfo): LiveFlavor {
  return { ...info, examples: bundledExamplesOf(info.languageId, libraryOf(info)) };
}

// The served flavors keep the server's order; the client-only SysML flavor comes last.
export function liveFlavors(served: readonly FlavorInfo[]): [LiveFlavor, ...LiveFlavor[]] {
  const sysml = withExamples(SYSML_FLAVOR_INFO);
  const [first, ...rest] = served.map(withExamples);
  if (first === undefined) {
    return [sysml];
  }
  return [first, ...rest, sysml];
}

export function findFlavor(flavors: readonly LiveFlavor[], id: string | null | undefined): LiveFlavor | undefined {
  return flavors.find((flavor) => {
    return flavor.id === id;
  });
}

export function findExample(flavor: Pick<LiveFlavor, 'examples'>, id: string | null | undefined): LiveExample | undefined {
  return flavor.examples.find((example) => {
    return example.id === id;
  });
}
