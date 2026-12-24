/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { FlavorInfo } from '../../lib/api/types';
import type { LiveOptions } from '../../lib/workspace/live';

function oxstsFlavor(id: string, displayName: string, library: string | null, libraryName: string | null): FlavorInfo {
  return {
    id,
    displayName,
    description: `${displayName} description`,
    languageId: 'oxsts',
    library,
    libraryName,
    fileName: 'snippet.semantifyr',
    verificationCommand: 'oxsts.case.verify',
    discoveryCommand: 'oxsts.case.discover',
    validateWitnessCommand: 'oxsts.case.validateWitness',
    validateWitnessByCase: false,
  };
}

export const servedFlavors: FlavorInfo[] = [
  oxstsFlavor('oxsts', 'Semantifyr', null, null),
  oxstsFlavor('oxsts-with-gamma-library', 'Semantifyr with the Gamma library', 'gamma', 'Gamma'),
  oxstsFlavor('oxsts-with-sysml-library', 'Semantifyr with the SysML v2 library', 'sysml', 'SysML v2'),
  {
    id: 'gamma',
    displayName: 'Gamma',
    description: 'Gamma description',
    languageId: 'gamma',
    library: 'gamma',
    libraryName: null,
    fileName: 'snippet.gamma',
    verificationCommand: 'gamma.case.verify',
    discoveryCommand: 'gamma.case.discover',
    validateWitnessCommand: 'gamma.witness.validate',
    validateWitnessByCase: true,
  },
];

export const servedServer: NonNullable<LiveOptions['server']> = {
  fetchFlavors: async () => {
    return [...servedFlavors];
  },
  fetchPortfolios: async () => {
    return {
      portfolios: [
        { id: 'smart', displayName: 'Smart full', description: '', unavailable: null, combined: true, backends: [], legs: [] },
        { id: 'theta', displayName: 'Theta', description: '', unavailable: null, combined: false, backends: [], legs: [] },
      ],
      defaultPortfolio: 'smart',
    };
  },
};
