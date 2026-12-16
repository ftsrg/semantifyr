/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { PortfolioInfo } from '@semantifyr/editor-common';

export const smart: PortfolioInfo = {
    id: 'smart',
    displayName: 'Smart',
    description: 'Runs the installed backends in stages.',
    combined: true,
    backends: [{ id: 'theta', displayName: 'Theta' }, { id: 'nuxmv', displayName: 'nuXmv' }],
    legs: [],
    unavailable: null,
};

export const theta: PortfolioInfo = {
    id: 'theta',
    displayName: 'Theta',
    description: 'Runs Theta configurations side by side.',
    combined: false,
    backends: [{ id: 'theta', displayName: 'Theta' }],
    legs: [],
    unavailable: {
        reason: 'theta-xsts-cli is not on PATH',
        hints: [
            'Put theta-xsts-cli on PATH.',
            'Or install Docker.',
        ],
    },
};
