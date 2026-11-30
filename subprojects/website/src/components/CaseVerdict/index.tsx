/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type React from 'react';
import { VerdictMark } from '@semantifyr/editor-common/marks';
import type { Verdict } from '@semantifyr/editor-common';
import type { ExpectedVerdict, PageModel } from '@site/src/components/LiveEmbed';
import styles from './styles.module.css';

const VERDICT_WORDS: Readonly<Record<Verdict, string>> = {
  passed: 'Passed',
  failed: 'Failed',
  inconclusive: 'Inconclusive',
  error: 'Error',
};

const VERDICT_OF: Readonly<Record<ExpectedVerdict, Verdict | null>> = {
  Passed: 'passed',
  Failed: 'failed',
  Unknown: null,
};

export default function CaseVerdict({ example, name }: { example: PageModel; name: string }): React.JSX.Element {
  const expected = example.verdicts[name];
  if (expected === undefined) {
    throw new Error(`The manifest beside ${example.file} has no case ${name}`);
  }
  const verdict = VERDICT_OF[expected];
  if (verdict === null) {
    throw new Error(`The manifest gives the case ${name} of ${example.file} an unknown verdict, which a page cannot show`);
  }
  return (
    <span className={`${styles.verdict} status-${verdict}`}>
      <code>{name}</code>
      <VerdictMark status={verdict} />
      <span className={styles.word}>{VERDICT_WORDS[verdict]}</span>
    </span>
  );
}
