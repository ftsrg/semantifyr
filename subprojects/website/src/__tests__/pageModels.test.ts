/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect, it } from 'vitest';

import { pageModelSources } from '../plugins/pageModels';

function folderOf(alias: string): string {
  return `models/${alias.slice(1)}`;
}

describe('pageModelSources', () => {
  it('writes the models a page imports under a page model alias, and no other import', () => {
    const page = [
      "import stage from '@oxsts-lesson-stages/junction-step1';",
      "import Tabs from '@theme/Tabs';",
      "import library from '@oxsts-library/standard';",
    ].join('\n');

    expect(pageModelSources([page], { models: [] }, folderOf)).toEqual({
      'oxsts-lesson-stages/junction-step1': { language: 'oxsts', file: 'models/oxsts-lesson-stages/junction-step1.semantifyr' },
    });
  });

  it('links only an example live serves to its example address', () => {
    const page = [
      "import served from '@oxsts-examples/level-crossing';",
      "import unserved from '@oxsts-examples/draft';",
    ].join('\n');

    expect(pageModelSources([page], { models: [{ file: 'level-crossing.semantifyr' }] }, folderOf)).toEqual({
      'oxsts-examples/level-crossing': { language: 'oxsts', file: 'models/oxsts-examples/level-crossing.semantifyr', example: 'level-crossing' },
      'oxsts-examples/draft': { language: 'oxsts', file: 'models/oxsts-examples/draft.semantifyr' },
    });
  });
});
