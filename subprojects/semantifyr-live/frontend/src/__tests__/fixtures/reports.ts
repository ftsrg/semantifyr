/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { ReportTrace, ReportVerdict, SoundnessDirection, VerificationReport } from '@semantifyr/editor-common'

export interface ReportSeed {
  verdict: ReportVerdict
  backendId: string
  seconds: number
  soundness?: SoundnessDirection
  trace?: ReportTrace | null
  message?: string
}

export function reportOf(seed: ReportSeed): VerificationReport {
  return {
    verificationCase: 'example::Case',
    portfolioId: 'smart',
    result: {
      metadata: { backendId: seed.backendId },
      verdict: seed.verdict,
      soundness: seed.soundness ?? 'Exact',
      metrics: {
        totalDuration: `PT${seed.seconds}S`,
      },
      message: seed.message ?? null,
    },
    trace: seed.trace ?? null,
  }
}
