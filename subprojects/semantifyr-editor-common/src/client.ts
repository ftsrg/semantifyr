/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type {
    PortfoliosResponse,
    Range,
    VerificationCaseResult,
    VerificationCaseSpecification,
    WitnessValidationRequest,
    WitnessValidationResult,
} from "./wire.ts";

export interface CancellationToken {
    readonly isCancellationRequested: boolean;
    onCancellationRequested(listener: () => void): { dispose(): void };
}

export interface LspClient {
    sendRequest(method: string, params?: unknown, token?: CancellationToken): Promise<unknown>;
    sendNotification(method: string, params?: unknown): void;
}

export async function discoverVerificationCases(
    client: LspClient,
    discoveryCommand: string,
    fileUri: string,
): Promise<VerificationCaseSpecification[]> {
    const result = await client.sendRequest("workspace/executeCommand", {
        command: discoveryCommand,
        arguments: [fileUri],
    }) as VerificationCaseSpecification[] | null | undefined;
    return result ?? [];
}

export async function requestPortfolios(client: LspClient): Promise<PortfoliosResponse> {
    return await client.sendRequest("semantifyr/portfolios") as PortfoliosResponse;
}

export interface VerificationCaseLocation {
    uri: string;
    range: Range;
}

export interface WitnessValidationLocation extends VerificationCaseLocation {
    witnessUri?: string;
}

// the server leaves out the fields that are null
const EMPTY_RESULT: VerificationCaseResult = {
    status: null,
    message: null,
    portfolioId: null,
    report: null,
    witnessUri: null,
    traceUri: null,
    errors: null,
};

interface VerifyCaseOptions {
    portfolio?: string;
    token?: CancellationToken;
}

export async function verifyCase(
    client: LspClient,
    verificationCommand: string,
    location: VerificationCaseLocation,
    options: VerifyCaseOptions = {},
): Promise<VerificationCaseResult | null> {
    const result = await executeLocationCommand(client, verificationCommand, location, options) as Partial<VerificationCaseResult> | null;
    return result === null ? null : { ...EMPTY_RESULT, ...result };
}

export async function validateWitness(
    client: LspClient,
    validationCommand: string,
    location: WitnessValidationLocation,
    options: VerifyCaseOptions = {},
): Promise<WitnessValidationResult | null> {
    return await executeLocationCommand(client, validationCommand, location, options) as WitnessValidationResult | null;
}

export function witnessValidationLocation(
    caseLocation: VerificationCaseLocation,
    witnessUri: string,
    byCase: boolean,
): WitnessValidationLocation {
    if (byCase) {
        return { ...caseLocation, witnessUri };
    }
    return {
        uri: witnessUri,
        range: { start: { line: 0, character: 0 }, end: { line: 0, character: 0 } },
    };
}

async function executeLocationCommand(
    client: LspClient,
    command: string,
    location: WitnessValidationLocation,
    options: VerifyCaseOptions,
): Promise<unknown> {
    const args: WitnessValidationRequest = {
        uri: location.uri,
        range: location.range,
        ...(location.witnessUri ? { witnessUri: location.witnessUri } : {}),
        ...(options.portfolio ? { portfolio: options.portfolio } : {}),
    };
    const params = { command, arguments: [args] };
    // vscode-jsonrpc sends a trailing undefined as a second positional parameter, which lsp4j rejects
    if (options.token) {
        return await client.sendRequest("workspace/executeCommand", params, options.token);
    }
    return await client.sendRequest("workspace/executeCommand", params);
}
