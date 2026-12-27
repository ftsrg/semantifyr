/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { type ReportTrace, type ReportVerdict, STATUS_OF_VERDICT, type VerificationCaseResult, type VerificationCaseSpecification, type VerificationReport, type VerificationStatus } from '@semantifyr/editor-common';

export const modelUri = 'file:///workspace/lamp.semantifyr';

export const witnessUri = 'file:/tmp/semantifyr/lamp.Safe/witness.semantifyr';

export const resolutionNote = "Portfolio 'all-agree' resolved to Passed from theta:cegar-expl-pred-combined over spin:safe-dfs=Failed (not trusted, UnderApproximating)";

export const safeCase: VerificationCaseSpecification = {
    id: 'lamp::Safe',
    label: 'Safe',
    location: { uri: modelUri, range: { start: { line: 3, character: 0 }, end: { line: 7, character: 1 } } },
};

export const reachableCase: VerificationCaseSpecification = {
    id: 'lamp::Reachable',
    label: 'Reachable',
    location: { uri: modelUri, range: { start: { line: 9, character: 0 }, end: { line: 12, character: 1 } } },
};

export const counterexample: ReportTrace = {
    variables: [],
    initial: { state: 0, calls: [] },
    states: [
        { values: { 'root.lamp.on': false, 'root.lamp.brightness': 0 }, properties: [] },
        { values: { 'root.lamp.on': true, 'root.lamp.brightness': 2 }, properties: [] },
    ],
    steps: [
        {
            source: 0,
            target: 1,
            elapsed: 0,
            calls: [{ self: 'root.lamp', transition: 'lamp::Lamp::toggle', arguments: { brightness: 2 }, calls: [] }],
        },
    ],
    constants: [],
    absent: [],
};

function reportOf(verdict: ReportVerdict, trace: ReportTrace | null, message: string | null): VerificationReport {
    return {
        verificationCase: 'lamp::Safe',
        portfolioId: 'theta',
        result: {
            metadata: { backendId: 'theta-cegar-expl' },
            verdict,
            soundness: 'Exact',
            metrics: {
                totalDuration: 'PT1S',
            },
            message,
        },
        warnings: [],
        trace,
    };
}

export function result(status: VerificationStatus, trace: ReportTrace | null = null, message: string | null = null): VerificationCaseResult {
    const verdict = Object.entries(STATUS_OF_VERDICT).find(([, statusOfVerdict]) => {
        return statusOfVerdict === status;
    })?.[0] as ReportVerdict | undefined;
    if (verdict === undefined) {
        return { status, message, portfolioId: 'theta', report: null, witnessUri: null, traceUri: null, errors: null };
    }
    return { status: null, message: null, portfolioId: null, report: reportOf(verdict, trace, message), witnessUri: trace === null ? null : witnessUri, traceUri: null, errors: null };
}

export function validationReport(): VerificationReport {
    const report = reportOf('Passed', null, null);
    return {
        ...report,
        result: {
            ...report.result,
            metadata: { ...report.result.metadata, backendId: 'spin-safe-dfs' },
            soundness: 'UnderApproximating',
            metrics: { ...report.result.metrics, totalDuration: 'PT1.503S' },
        },
    };
}
