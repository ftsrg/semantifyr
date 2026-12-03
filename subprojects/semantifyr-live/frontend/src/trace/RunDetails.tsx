/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type React from 'react'
import { formatSeconds, isoDurationToMs, soundnessLabel, type VerificationReport } from '@semantifyr/editor-common'

import type { PortfolioInfo } from '../lib/api/types'
import { useStore } from '../lib/stores/useStore'
import type { VerificationCaseState } from '../lib/verification/state'
import { waitedPhrase } from '../lib/workspace/caseRows'
import { useLive } from '../lib/workspace/liveContext'
import { portfolioName } from '../lib/workspace/portfolioChoices'

// a backend is named by the part of its id before the configuration
function backendNameOf(portfolios: readonly PortfolioInfo[], backendId: string | null | undefined): string | null {
  if (!backendId) {
    return null
  }
  const backend = backendId.split(':')[0] ?? backendId
  return portfolios.flatMap((portfolio) => {
    return portfolio.backends
  }).find((candidate) => {
    return candidate.id === backend
  })?.displayName ?? backend
}

function runLine(portfolios: readonly PortfolioInfo[], report: VerificationReport | undefined, portfolioId: string | undefined, waited: number | undefined): string {
  const result = report?.result
  const backend = backendNameOf(portfolios, result?.metadata.backendId)
  return [
    result === undefined ? null : formatSeconds(isoDurationToMs(result.metrics.totalDuration)),
    waitedPhrase(waited),
    portfolioId === undefined ? null : portfolioName(portfolios, portfolioId),
    backend === null ? null : `decided by ${backend}`,
    result === undefined ? null : soundnessLabel(result.soundness),
  ]
    .filter((part) => {
      return part !== null
    })
    .join(', ')
}

function validationRunLine(portfolios: readonly PortfolioInfo[], caseState: VerificationCaseState): string {
  return runLine(portfolios, caseState.validationReport, caseState.validationPortfolioIdUsed, caseState.validationWaited)
}

function validationLine(portfolios: readonly PortfolioInfo[], caseState: VerificationCaseState, chosen: string | undefined): string {
  if (caseState.validating === true) {
    return `${caseState.validationServerState === 'Running' ? 'validating' : 'queued'}, ${portfolioName(portfolios, chosen)}`
  }
  switch (caseState.witnessValidation) {
    case undefined:
    case 'cancelled':
      return 'not run'
    case 'valid':
      return `validated, ${validationRunLine(portfolios, caseState)}`
    default:
      return `validation failed, ${validationRunLine(portfolios, caseState)}`
  }
}

export function RunDetails({ caseState }: { caseState: VerificationCaseState }): React.JSX.Element {
  const live = useLive()
  const portfolios = useStore(live.catalog, (catalog) => {
    return catalog.portfolios
  })
  useStore(live.settings)
  const chosen = live.validationPortfolioId()
  return (
    <div className="run-details" data-testid="run-details">
      <span className="run-line">
        <span className="run-label">Verification</span>
        <span>{runLine(portfolios, caseState.report, caseState.portfolioId, caseState.waited)}</span>
      </span>
      <span className="run-line">
        <span className="run-label">Validation</span>
        <span>{validationLine(portfolios, caseState, chosen)}</span>
      </span>
    </div>
  )
}
