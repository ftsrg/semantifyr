/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

interface Position {
    line: number;
    character: number;
}

export interface Range {
    start: Position;
    end: Position;
}

export interface Location {
    uri: string;
    range: Range;
}

export interface NavigateToParams {
    locations: Location[];
}

export interface VerificationCaseSpecification {
    id: string;
    label: string;
    location: Location;
}

export interface VerificationCaseRequest {
    uri: string;
    range: Range;
    portfolio?: string;
}

export interface WitnessValidationRequest extends VerificationCaseRequest {
    witnessUri?: string;
}

export const VerificationStatus = {
    Passed: "passed",
    Failed: "failed",
    Inconclusive: "inconclusive",
    Timeout: "timeout",
    NotSupported: "not_supported",
    Errored: "errored",
    Cancelled: "cancelled",
} as const;

export type VerificationStatus = (typeof VerificationStatus)[keyof typeof VerificationStatus];

type ResultStatus = Exclude<VerificationStatus, typeof VerificationStatus.Cancelled>;

type Verdict = "passed" | "failed" | "inconclusive" | "error";

export function verdictOfStatus(status: ResultStatus): Verdict {
    switch (status) {
        case VerificationStatus.Passed:
            return "passed";
        case VerificationStatus.Failed:
            return "failed";
        case VerificationStatus.Errored:
            return "error";
        case VerificationStatus.Inconclusive:
        case VerificationStatus.Timeout:
        case VerificationStatus.NotSupported:
            return "inconclusive";
    }
}

export type ReportVerdict =
    | "Passed"
    | "Failed"
    | "Inconclusive"
    | "Timeout"
    | "Errored"
    | "NotSupported";

export type SoundnessDirection =
    | "Exact"
    | "OverApproximating"
    | "UnderApproximating";

export type ReportValue =
    | boolean
    | number
    | string
    | null
    | ReportValue[]
    | { [field: string]: ReportValue };

type Fraction = number | string;

export interface ReportCall {
    self: string;
    transition: string;
    arguments: Record<string, ReportValue>;
    calls: ReportCall[];
}

interface ReportInitialEntry {
    state: number;
    calls: ReportCall[];
}

export interface ReportObservation {
    self: string;
    property: string;
}

export interface ReportPropertyValue extends ReportObservation {
    value: ReportValue;
}

export interface ReportState {
    values: Record<string, ReportValue>;
    properties: ReportPropertyValue[];
}

export interface ReportStep {
    source: number;
    target: number;
    elapsed: Fraction;
    calls: ReportCall[];
}

export interface ReportTrace {
    variables: {
        type: {
            name: string;
        };
    }[];
    initial: ReportInitialEntry;
    states: ReportState[];
    steps: ReportStep[];
    constants: ReportPropertyValue[];
    absent: ReportObservation[];
}

interface ReportResult {
    metadata: {
        backendId: string | null;
    };
    verdict: ReportVerdict;
    soundness: SoundnessDirection;
    metrics: {
        totalDuration: string;
    };
    message: string | null;
}

export interface ReportWarning {
    description: string;
    location: string;
    qualifiedName: string | null;
}

export interface VerificationReport {
    verificationCase: string;
    portfolioId: string;
    result: ReportResult;
    warnings: ReportWarning[];
    trace: ReportTrace | null;
}

export interface LocatedError {
    description: string;
    location: string;
    qualifiedName: string | null;
}

export interface VerificationCaseResult {
    status: VerificationStatus | null;
    message: string | null;
    portfolioId: string | null;
    report: VerificationReport | null;
    witnessUri: string | null;
    traceUri: string | null;
    errors: LocatedError[] | null;
}

export const WitnessValidationStatus = {
    Valid: "valid",
    Invalid: "invalid",
    Inconclusive: "inconclusive",
    Errored: "errored",
    Timeout: "timeout",
    Cancelled: "cancelled",
} as const;

export type WitnessValidationStatus = (typeof WitnessValidationStatus)[keyof typeof WitnessValidationStatus];

export interface WitnessValidationResult {
    status: WitnessValidationStatus;
    message: string | null;
    portfolioId: string | null;
    report: VerificationReport | null;
}

export const CompiledOxstsStatus = {
    Compiled: "compiled",
    Errored: "errored",
} as const;

export type CompiledOxstsStatus = (typeof CompiledOxstsStatus)[keyof typeof CompiledOxstsStatus];

export interface CompiledOxstsResult {
    status: CompiledOxstsStatus;
    oxsts: string | null;
    message: string | null;
}

export interface BackendInfo {
    id: string;
    displayName: string;
}

export interface LegInfo {
    backend: BackendInfo;
    configuration: string;
    soundness: SoundnessDirection;
}

export interface PortfolioUnavailability {
    reason: string;
    hints: string[];
}

export interface PortfolioInfo {
    id: string;
    displayName: string;
    description: string;
    combined: boolean;
    backends: BackendInfo[];
    legs: LegInfo[];
    unavailable: PortfolioUnavailability | null;
}

export interface PortfoliosResponse {
    portfolios: PortfolioInfo[];
    defaultPortfolio: string;
}

export type ThetaExecutor = "auto" | "shell" | "docker";

export type ArtifactsLocation = "temporary" | "workspace";

export interface ServerSettings {
    portfolio?: string | undefined;
    timeoutSeconds?: number | undefined;
    theta?: {
        executor?: ThetaExecutor | undefined;
        dockerImage?: string | undefined;
    };
    artifacts?: {
        location?: ArtifactsLocation | undefined;
        preset?: string | undefined;
    };
    optimization?: {
        level?: string | undefined;
    };
}
