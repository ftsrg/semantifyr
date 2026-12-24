/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { beforeEach, describe, expect, it } from 'vitest';
import { renderTrace, WitnessView } from '../witness.js';
import { registerOutputChannel } from '../outputChannel.js';
import { counterexample, validationReport, resolutionNote, result, witnessUri } from './fixtures.js';
import { createExtensionContext, resetVscode, state, TestItem, TestMessage, Uri, ViewColumn, commands, window, workspace } from './stubs/vscode.js';
import type { ReportTrace, WitnessValidationResult } from '@semantifyr/editor-common';

describe('renderTrace', () => {
    it('gives a result without a report its status, portfolio and message alone', () => {
        expect(renderTrace('Safe', result('cancelled', null, 'Verification cancelled'))).toBe([
            '# Safe',
            '',
            'Verdict: cancelled (portfolio theta) - Verification cancelled',
            '',
        ].join('\n'));
    });

    it('lists the calls and the state changes of each step', () => {
        expect(renderTrace('Safe', result('failed', counterexample))).toBe([
            '# Safe',
            '',
            'Verdict: failed (backend theta-cegar-expl, portfolio theta, exact)',
            '',
            `Witness: ${witnessUri}`,
            '',
            '## Init',
            '',
            'No calls.',
            '',
            'State:',
            '',
            '| Variable | Value |',
            '| --- | --- |',
            '| `root.lamp.on` | `false` |',
            '| `root.lamp.brightness` | `0` |',
            '',
            '## Step 1',
            '',
            'Calls:',
            '',
            '- `root.lamp.toggle(brightness=2)`',
            '',
            'Changes:',
            '',
            '| Variable | Value |',
            '| --- | --- |',
            '| `root.lamp.on` | `true` |',
            '| `root.lamp.brightness` | `2` |',
            '',
        ].join('\n'));
    });

    it('lists the Gamma trace before the witness of a result that has both', () => {
        const traceUri = 'file:/tmp/semantifyr/crossroads.Green/trace.get';

        expect(renderTrace('Safe', { ...result('failed', counterexample), traceUri }).split('\n').slice(4, 7)).toEqual([`Gamma trace: ${traceUri}`, '', `Witness: ${witnessUri}`]);
    });

    it('names a trace by its language', () => {
        const traceUri = 'file:/tmp/semantifyr/crossroads.Green/trace.sysml';

        expect(renderTrace('Safe', { ...result('failed', counterexample), traceUri }).split('\n')[4]).toBe(`SysML trace: ${traceUri}`);
    });

    it('appends the message of a passed verdict to the verdict line', () => {
        const document = renderTrace('Safe', result('passed', counterexample, resolutionNote));

        expect(document.split('\n')[2]).toBe(`Verdict: passed (backend theta-cegar-expl, portfolio theta, exact) - ${resolutionNote}`);
    });

    it.each([null, ''])('keeps the verdict line of a passed verdict with the message %j bare', (message) => {
        const document = renderTrace('Safe', result('passed', counterexample, message));

        expect(document.split('\n')[2]).toBe('Verdict: passed (backend theta-cegar-expl, portfolio theta, exact)');
    });

    it('names the soundness of a verdict that is not exact from its report', () => {
        const passed = result('passed', counterexample);
        const underApproximating = { ...passed, report: { ...passed.report!, result: { ...passed.report!.result, soundness: 'UnderApproximating' as const } } };

        expect(renderTrace('Safe', underApproximating).split('\n')[2]).toBe('Verdict: passed (backend theta-cegar-expl, portfolio theta, under-approximating)');
    });

    it('adds the witness validation below the verdict', () => {
        const validation: WitnessValidationResult = { status: 'invalid', message: 'spurious', portfolioId: 'smart', report: null };

        const document = renderTrace('Safe', result('failed', counterexample), validation);

        expect(document.split('\n').slice(2, 5)).toEqual([
            'Verdict: failed (backend theta-cegar-expl, portfolio theta, exact)',
            '',
            'Validation: Witness invalid (portfolio smart) - spurious',
        ]);
    });

    it('names the validation\'s backend, duration and soundness from its report', () => {
        const validation: WitnessValidationResult = { status: 'valid', message: null, portfolioId: 'smart', report: validationReport() };

        const document = renderTrace('Safe', result('failed', counterexample), validation);

        expect(document.split('\n')[4]).toBe('Validation: Witness valid (backend spin-safe-dfs, portfolio smart, 1.5 s, under-approximating)');
    });

    it('marks an observed value the backend could not hold as absent at the start', () => {
        const document = renderTrace('Safe', result('failed', { ...counterexample, absent: [{ self: 'root.lamp', property: 'lamp::Lamp::heat' }] }));

        expect(document.split('\n')).toContain('| `root.lamp.heat()` | absent |');
        expect(document.split('absent')).toHaveLength(2);
    });

    it('leaves out a missing witness and backend', () => {
        const trace: ReportTrace = {
            ...counterexample,
            initial: { state: 0, calls: [] },
            states: [{ values: { 'root.mode': 'A' }, properties: [] }, { values: { 'root.mode': 'A | B' }, properties: [] }],
            steps: [{ source: 0, target: 1, elapsed: 0, calls: [] }],
        };
        const passed = result('passed', trace);
        const report = { ...passed.report!, result: { ...passed.report!.result, metadata: { ...passed.report!.result.metadata, backendId: null } } };

        const document = renderTrace('Reachable', { ...passed, report, witnessUri: null });

        expect(document).toBe([
            '# Reachable',
            '',
            'Verdict: passed (portfolio theta, exact)',
            '',
            '## Init',
            '',
            'No calls.',
            '',
            'State:',
            '',
            '| Variable | Value |',
            '| --- | --- |',
            '| `root.mode` | `A` |',
            '',
            '## Step 1',
            '',
            'No calls.',
            '',
            'Changes:',
            '',
            '| Variable | Value |',
            '| --- | --- |',
            '| `root.mode` | `A \\| B` |',
            '',
        ].join('\n'));
    });
});

describe('renderTrace of what the report adds', () => {
    it('gives each step its elapsed time in a timed model', () => {
        const trace: ReportTrace = { ...counterexample, steps: [{ source: 0, target: 1, elapsed: '3/2', calls: [] }] };

        expect(renderTrace('Safe', result('failed', trace))).toContain('## Step 1\n\nElapsed: 3/2\n');
    });
});

describe('WitnessView', () => {
    const modelUri = Uri.parse('file:///workspace/lamp.semantifyr');
    let view: WitnessView;
    let item: TestItem;

    beforeEach(() => {
        resetVscode();
        const context = createExtensionContext('/extension');
        registerOutputChannel(context as never);
        view = new WitnessView();
        view.register(context as never);
        item = new TestItem('lamp::Safe', 'Safe', modelUri);
    });

    function showWitness(argument: unknown) {
        return state.commands.get('semantifyr.witness.show')!(argument);
    }

    it('opens the witness read-only beside the model and the trace next to it', async () => {
        view.record(item as never, result('failed', counterexample));

        await showWitness({ test: item, message: new TestMessage('property violated') });

        const [witnessTarget, witnessOptions] = window.showTextDocument.mock.calls[0]!;
        expect((witnessTarget as Uri).toString()).toBe('file:///tmp/semantifyr/lamp.Safe/witness.semantifyr');
        expect(witnessOptions).toEqual({ viewColumn: ViewColumn.Beside, preview: false });
        expect(commands.executeCommand).toHaveBeenCalledWith('workbench.action.files.setActiveEditorReadonlyInSession');

        const [traceDocument, traceOptions] = window.showTextDocument.mock.calls[1]!;
        expect(traceOptions).toEqual({ viewColumn: ViewColumn.Two, preview: false });
        const document = traceDocument as { uri: Uri; languageId: string; getText(): string };
        expect(document.uri.scheme).toBe('semantifyr-trace');
        expect(document.uri.path).toBe('/Safe.md');
        expect(document.languageId).toBe('markdown');
        expect(document.getText()).toBe(renderTrace('Safe', result('failed', counterexample)));
    });

    it('accepts the test item itself from the test explorer', async () => {
        view.record(item as never, result('failed', counterexample));

        await showWitness(item);

        expect(window.showTextDocument).toHaveBeenCalledTimes(2);
    });

    it('opens only the trace when the result carries no witness file', async () => {
        view.record(item as never, { ...result('passed', counterexample), witnessUri: null });

        await showWitness(item);

        expect(window.showTextDocument).toHaveBeenCalledTimes(1);
        expect(window.showTextDocument.mock.calls[0]![1]).toEqual({ viewColumn: ViewColumn.Beside, preview: false });
        expect(commands.executeCommand).not.toHaveBeenCalledWith('workbench.action.files.setActiveEditorReadonlyInSession');
    });

    it('reports a witness file it cannot open and still opens the trace', async () => {
        view.record(item as never, result('failed', counterexample));
        window.showTextDocument.mockRejectedValueOnce(new Error('file not found'));

        await showWitness(item);

        expect(window.showErrorMessage).toHaveBeenCalledWith(`Cannot open the witness ${witnessUri}: file not found\n`);
        expect(String((window.showTextDocument.mock.calls[1]![0] as { uri: Uri }).uri)).toMatch(/^semantifyr-trace:/);
    });

    it('says so when the case has no witness', async () => {
        await showWitness(item);
        await showWitness(undefined);

        expect(window.showInformationMessage.mock.calls).toEqual([['No witness for Safe.'], ['No witness for this test.']]);
        expect(window.showTextDocument).not.toHaveBeenCalled();
    });

    it('keeps one trace document per case and refreshes it on a rerun', async () => {
        const changes: string[] = [];
        view.onDidChange((uri) => {
            return changes.push(String(uri));
        });
        const other = new TestItem('lamp::Reachable', 'Reachable', modelUri);

        view.record(item as never, result('failed', counterexample));
        view.record(other as never, result('passed', counterexample));
        view.record(item as never, result('failed', counterexample, 'again'));

        expect(changes).toHaveLength(3);
        expect(changes[2]).toBe(changes[0]);
        expect(changes[1]).not.toBe(changes[0]);
        expect(view.provideTextDocumentContent(Uri.parse(changes[0]!) as never)).toContain('# Safe');
        expect(view.provideTextDocumentContent(Uri.parse(changes[1]!) as never)).toContain('# Reachable');
        expect(workspace.registerTextDocumentContentProvider).toHaveBeenCalledWith('semantifyr-trace', view);
    });
});

describe('WitnessView validation', () => {
    const modelUri = Uri.parse('file:///workspace/crossroads.gamma');
    let view: WitnessView;
    let item: TestItem;

    beforeEach(() => {
        resetVscode();
        const context = createExtensionContext('/extension');
        registerOutputChannel(context as never);
        view = new WitnessView();
        view.register(context as never);
        item = new TestItem('crossroads::ACanBeGreen', 'ACanBeGreen', modelUri);
    });

    function validateWitness(argument: unknown) {
        return state.commands.get('semantifyr.witness.validate')!(argument);
    }

    function validation(status: WitnessValidationResult['status'], message: string | null = null): WitnessValidationResult {
        return { status, message, portfolioId: 'smart', report: null };
    }

    function traceDocument(): string {
        return [...state.contentProviders.values()][0]!.provideTextDocumentContent(Uri.parse('semantifyr-trace:/ACanBeGreen.md?1'));
    }

    it('validates under a cancellable progress and adds the result to the trace', async () => {
        view.record(item as never, result('failed', counterexample), async () => {
            return validation('valid');
        });

        await validateWitness({ test: item });

        expect(window.withProgress.mock.calls[0]![0]).toEqual({ location: 15, title: 'Validating the witness of ACanBeGreen', cancellable: true });
        expect(window.showInformationMessage).toHaveBeenCalledWith('ACanBeGreen: Witness valid (portfolio smart)');
        expect(traceDocument()).toContain('Validation: Witness valid (portfolio smart)');
    });

    it.each([
        ['invalid', 'showErrorMessage', 'ACanBeGreen: Witness invalid (portfolio smart) - spurious\n'],
        ['errored', 'showErrorMessage', 'ACanBeGreen: Validation errored (portfolio smart) - spurious\n'],
        ['inconclusive', 'showWarningMessage', 'ACanBeGreen: Validation inconclusive (portfolio smart) - spurious'],
        ['timeout', 'showWarningMessage', 'ACanBeGreen: Validation timed out (portfolio smart) - spurious'],
    ] as const)('reports a %s witness through %s', async (status, method, text) => {
        view.record(item as never, result('failed', counterexample), async () => {
            return validation(status, 'spurious');
        });

        await validateWitness(item);

        expect(window[method]).toHaveBeenCalledWith(text);
    });

    it('reports a validator that throws as errored', async () => {
        view.record(item as never, result('failed', counterexample), async () => {
            throw new Error('connection closed');
        });

        await validateWitness(item);

        expect(window.showErrorMessage).toHaveBeenCalledWith('ACanBeGreen: Validation errored - connection closed\n');
    });

    it('drops the validation of a witness a rerun replaced', async () => {
        view.record(item as never, result('failed', counterexample), async () => {
            view.record(item as never, result('failed', counterexample, 'again'));
            return validation('valid');
        });

        await validateWitness(item);

        expect(window.showInformationMessage).not.toHaveBeenCalled();
        expect(traceDocument()).not.toContain('Validation:');
    });

    it('says so when the case has no witness to validate', async () => {
        view.record(item as never, result('failed', counterexample));

        await validateWitness(item);

        expect(window.showInformationMessage).toHaveBeenCalledWith('No witness for ACanBeGreen.');
        expect(window.withProgress).not.toHaveBeenCalled();
    });
});
