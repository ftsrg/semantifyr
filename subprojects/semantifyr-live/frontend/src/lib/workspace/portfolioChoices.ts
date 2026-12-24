/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { PortfolioInfo } from '@semantifyr/editor-common'

export interface PortfolioChoice {
  id: string
  name: string
  detail: string | null
}

interface PortfolioChoices {
  // the portfolios over every backend, before the single-backend ones
  combined: PortfolioChoice[]
  singleBackend: PortfolioChoice[]
}

function choiceOf(portfolio: PortfolioInfo): PortfolioChoice {
  return { id: portfolio.id, name: portfolio.displayName, detail: portfolio.description === '' ? null : portfolio.description }
}

// a portfolio whose backend the server does not have is not offered
export function portfolioChoices(portfolios: readonly PortfolioInfo[]): PortfolioChoices {
  const available = portfolios.filter((portfolio) => {
    return portfolio.unavailable === null
  })
  return {
    combined: available
      .filter((portfolio) => {
        return portfolio.combined
      })
      .map(choiceOf),
    singleBackend: available
      .filter((portfolio) => {
        return !portfolio.combined
      })
      .map(choiceOf),
  }
}

export function portfolioNameOf(portfolios: readonly PortfolioInfo[], id: string | undefined): string {
  return portfolios.find((portfolio) => {
    return portfolio.id === id
  })?.displayName ?? id ?? ''
}
