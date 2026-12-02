/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { createLspClient, registerSemantifyrSettingsSync } from '../clients/client-utils.js';
import { readSemantifyrSettings, readVerificationSettings, registerSettingPickers } from '../clients/settings.js';
import { createExtensionContext, resetVscode, state, window } from './stubs/vscode.js';
import { LanguageClient } from './stubs/vscode-languageclient-node.js';

function configureEverySetting() {
    state.configuration.set('semantifyr.portfolio', 'theta');
    state.configuration.set('semantifyr.timeoutSeconds', 42);
    state.configuration.set('semantifyr.theta.executor', 'docker');
    state.configuration.set('semantifyr.theta.dockerImage', 'example/theta:1.0');
    state.configuration.set('semantifyr.artifacts.location', 'workspace');
    state.configuration.set('semantifyr.artifacts.preset', 'debug');
    state.configuration.set('semantifyr.optimization.level', 'none');
    return {
        portfolio: 'theta',
        timeoutSeconds: 42,
        theta: { executor: 'docker', dockerImage: 'example/theta:1.0' },
        artifacts: { location: 'workspace', preset: 'debug' },
        optimization: { level: 'none' },
    };
}

beforeEach(() => {
    resetVscode();
});

afterEach(() => {
    LanguageClient.disposeAll();
});

describe('readSemantifyrSettings', () => {
    it('reads every setting into the server settings', () => {
        const expected = configureEverySetting();

        expect(readSemantifyrSettings()).toEqual(expected);
    });

    it('sends an unset Theta image empty, so the server takes its own', () => {
        expect(readSemantifyrSettings().theta?.dockerImage).toBe('');
    });
});

describe('readVerificationSettings', () => {
    it('auto-validates on the verification portfolio by default', () => {
        expect(readVerificationSettings()).toEqual({ autoValidate: true, validationPortfolio: undefined });
    });

    it('reads the configured values and keeps them out of the server settings', () => {
        const serverSettings = readSemantifyrSettings();
        state.configuration.set('semantifyr.verification.autoValidate', false);
        state.configuration.set('semantifyr.verification.validationPortfolio', 'all-agree');

        expect(readVerificationSettings()).toEqual({ autoValidate: false, validationPortfolio: 'all-agree' });
        expect(readSemantifyrSettings()).toEqual(serverSettings);
    });
});

describe('settings reaching the server', () => {
    it('passes the settings as initialization options', () => {
        const expected = configureEverySetting();

        const client = createLspClient('/extension/bin/oxsts.lang.ide', 'oxsts') as unknown as LanguageClient;

        expect(client.clientOptions.initializationOptions).toEqual({ semantifyr: expected });
        expect(client.clientOptions.documentSelector).toEqual([{ scheme: 'file', language: 'oxsts' }]);
    });

    it('sends the settings on start and on each change of a Semantifyr setting', async () => {
        const client = createLspClient('/extension/bin/oxsts.lang.ide', 'oxsts') as unknown as LanguageClient;
        const received: unknown[] = [];
        client.server.onNotification('workspace/didChangeConfiguration', (parameters: { settings: { semantifyr: { portfolio: string } } }) => {
            received.push(parameters.settings.semantifyr.portfolio);
        });

        const subscription = registerSemantifyrSettingsSync(client as never);
        await expect.poll(() => received).toEqual(['smart']);

        state.configuration.set('semantifyr.portfolio', 'theta');
        state.configurationChanged.fire({ affectsConfiguration: (section) => section === 'semantifyr' });
        await expect.poll(() => received).toEqual(['smart', 'theta']);

        state.configurationChanged.fire({ affectsConfiguration: (section) => section === 'editor' });
        subscription.dispose();
        state.configurationChanged.fire({ affectsConfiguration: () => true });
        const marked = new Promise<void>((resolve) => {
            client.server.onNotification('test/marker', () => {
                resolve();
            });
        });
        await client.sendNotification('test/marker');
        await marked;
        expect(received).toEqual(['smart', 'theta']);
    });
});

describe('setting pickers', () => {
    it.each([
        ['semantifyr.optimization.selectLevel', 'semantifyr.optimization.level', ['none', 'all']],
        ['semantifyr.artifacts.selectPreset', 'semantifyr.artifacts.preset', ['none', 'all', 'debug']],
    ])('%s offers what the server answers and writes the pick into %s', async (command, setting, offered) => {
        const client = new LanguageClient('oxstsLSP', 'Semantifyr Language Server', undefined, {});
        LanguageClient.respond = (_client, method) => {
            return method === 'semantifyr/settings/options' ? { optimizationLevels: ['none', 'all'], artifactPresets: ['none', 'all', 'debug'] } : null;
        };
        registerSettingPickers(createExtensionContext('/extension') as never, client as never);
        window.showQuickPick.mockResolvedValueOnce('none');

        await state.commands.get(command)!();

        expect(window.showQuickPick.mock.calls[0]![0]).toEqual(offered);
        expect(state.configuration.get(setting)).toBe('none');
    });

    it('leaves the setting as it is when nothing is picked', async () => {
        const client = new LanguageClient('oxstsLSP', 'Semantifyr Language Server', undefined, {});
        LanguageClient.respond = () => {
            return { optimizationLevels: ['none', 'all'], artifactPresets: [] };
        };
        registerSettingPickers(createExtensionContext('/extension') as never, client as never);

        await state.commands.get('semantifyr.optimization.selectLevel')!();

        expect(state.configuration.has('semantifyr.optimization.level')).toBe(false);
    });
});
