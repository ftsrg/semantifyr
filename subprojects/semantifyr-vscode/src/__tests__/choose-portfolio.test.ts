/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { PortfoliosResponse } from '@semantifyr/editor-common';
import { registerChoosePortfolioCommand } from '../clients/choose-portfolio.js';
import { smart, theta } from './portfolio-fixtures.js';
import { commands, ConfigurationTarget, resetVscode, state, window } from './stubs/vscode.js';
import { LanguageClient } from './stubs/vscode-languageclient-node.js';

interface PickedItem {
    label: string;
    description: string;
    detail: string;
}

const answer: PortfoliosResponse = { portfolios: [smart, theta], defaultPortfolio: 'smart' };

let methods: string[];

function pick(label: string | undefined) {
    window.showQuickPick.mockImplementation(async (items: unknown[]) => {
        return (items as PickedItem[]).find((item) => {
            return item.label === label;
        });
    });
}

async function choose() {
    await commands.executeCommand('semantifyr.portfolio.choose');
}

beforeEach(() => {
    resetVscode();
    methods = [];
    LanguageClient.respond = (_client, method) => {
        methods.push(method);
        return answer;
    };
    registerChoosePortfolioCommand(new LanguageClient('oxstsLSP', 'Semantifyr Language Server', undefined, {}) as never);
});

afterEach(() => {
    LanguageClient.disposeAll();
});

describe('Choose Portfolio', () => {
    it('offers every portfolio the language server answers, one that cannot run with its reason', async () => {
        pick(undefined);

        await choose();

        expect(methods).toEqual(['semantifyr/portfolios']);
        expect(window.showQuickPick.mock.calls[0]![0]).toMatchObject([
            { label: 'smart', description: 'Smart', detail: 'Runs the installed backends in stages.' },
            { label: 'theta', description: 'Theta', detail: 'Runs Theta configurations side by side. Unavailable: theta-xsts-cli is not on PATH' },
        ]);
    });

    it.each([
        [undefined, 'Now smart'],
        ['theta', 'Now theta'],
    ])('names the portfolio in effect with the setting %j', async (portfolio, placeHolder) => {
        if (portfolio !== undefined) {
            state.configuration.set('semantifyr.portfolio', portfolio);
        }
        pick(undefined);

        await choose();

        expect(window.showQuickPick.mock.calls[0]![1]).toMatchObject({ placeHolder });
    });

    it.each([
        [undefined, ConfigurationTarget.Global],
        ['smart', ConfigurationTarget.Workspace],
    ])('sets the picked portfolio where the setting takes effect, with the workspace value %j', async (workspaceValue, target) => {
        if (workspaceValue !== undefined) {
            state.workspaceConfiguration.set('semantifyr.portfolio', workspaceValue);
        }
        pick('theta');

        await choose();

        expect(state.configurationUpdates).toEqual([{ name: 'semantifyr.portfolio', value: 'theta', target }]);
    });

    it('leaves the setting alone when the pick is dismissed', async () => {
        pick(undefined);

        await choose();

        expect(state.configurationUpdates).toEqual([]);
    });
});
