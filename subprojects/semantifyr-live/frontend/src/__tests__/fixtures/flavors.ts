/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { FlavorInfo } from '../../lib/api/types';

function oxstsFlavor(id: string, displayName: string, library: string | null): FlavorInfo {
  return {
    id,
    displayName,
    description: `${displayName} description`,
    languageId: 'oxsts',
    library,
    fileName: 'snippet.semantifyr',
    verificationCommand: 'oxsts.case.verify',
    discoveryCommand: 'oxsts.case.discover',
    validateWitnessCommand: 'oxsts.case.validateWitness',
    validateWitnessByCase: false,
  };
}

export const servedFlavors: FlavorInfo[] = [
  oxstsFlavor('oxsts', 'Semantifyr', null),
  oxstsFlavor('oxsts-with-gamma-library', 'Semantifyr with the Gamma library', 'gamma'),
  oxstsFlavor('oxsts-with-sysml-library', 'Semantifyr with the SysML v2 library', 'sysml'),
  {
    id: 'gamma',
    displayName: 'Gamma',
    description: 'Gamma description',
    languageId: 'gamma',
    library: 'gamma',
    fileName: 'snippet.gamma',
    verificationCommand: 'gamma.case.verify',
    discoveryCommand: 'gamma.case.discover',
    validateWitnessCommand: 'gamma.witness.validate',
    validateWitnessByCase: true,
  },
];
