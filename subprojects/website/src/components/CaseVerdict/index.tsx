/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type React from 'react';
import { VerdictMark } from '@semantifyr/editor-common/marks';
import examples from '@site/models/examples/manifest.json';
import stages from '@site/models/tutorial/manifest.json';
import type { PageModel } from '../LiveEmbed';
import styles from './styles.module.css';

const VERDICT_OF = {
  Passed: 'passed',
  Failed: 'failed',
} as const;

const MODELS = [
  ...stages.models,
  ...examples.models,
];

export default function CaseVerdict({ model, name }: { model: PageModel; name: string }): React.JSX.Element {
  const file = model.file.slice(model.file.lastIndexOf('/') + 1);
  const verdict = MODELS.find((candidate) => {
    return candidate.file === file;
  })?.cases.find((candidate) => {
    return candidate.name === name;
  })?.verdict;
  if (verdict !== 'Passed' && verdict !== 'Failed') {
    throw new Error(`The case ${name} of ${file} has the verdict ${verdict}, not Passed or Failed`);
  }
  const status = VERDICT_OF[verdict];
  return (
    <span className={`${styles.verdict} status-${status}`}>
      <code>{name}</code>
      <VerdictMark status={status} />
      <span className={styles.word}>{verdict}</span>
    </span>
  );
}
