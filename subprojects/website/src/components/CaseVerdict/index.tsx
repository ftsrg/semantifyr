/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type React from 'react';
import { VerdictMark } from '@semantifyr/editor-common/marks';
import styles from './styles.module.css';

const VERDICT_OF = {
  Passed: 'passed',
  Failed: 'failed',
} as const;

export default function CaseVerdict({ name, verdict }: { name: string; verdict: keyof typeof VERDICT_OF }): React.JSX.Element {
  if (!Object.hasOwn(VERDICT_OF, verdict)) {
    throw new Error(`The case ${name} has the verdict ${verdict}, not Passed or Failed`);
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
