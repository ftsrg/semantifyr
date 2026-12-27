/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import {
    type ReportVerdict,
    type SoundnessDirection,
    type VerificationCaseResult,
    type VerificationReport,
    VerificationStatus,
    type WitnessValidationResult,
    WitnessValidationStatus,
} from "./wire.ts";

export const STATUS_OF_VERDICT: Readonly<Record<ReportVerdict, VerificationStatus>> = {
    Passed: VerificationStatus.Passed,
    Failed: VerificationStatus.Failed,
    Inconclusive: VerificationStatus.Inconclusive,
    Timeout: VerificationStatus.Timeout,
    Errored: VerificationStatus.Errored,
    NotSupported: VerificationStatus.NotSupported,
};

export function caseOutcomeOf(result: VerificationCaseResult) {
    if (result.report !== null) {
        return {
            status: STATUS_OF_VERDICT[result.report.result.verdict],
            message: result.message ?? result.report.result.message,
            portfolioId: result.report.portfolioId,
        };
    }
    return {
        status: result.status ?? VerificationStatus.Errored,
        message: result.message,
        portfolioId: result.portfolioId,
    };
}

export function warningLinesOf(report: VerificationReport | null): string[] {
    return report?.warnings.map((warning) => {
        return `Warning: ${warning.location}: ${warning.description}`;
    }) ?? [];
}

export function soundnessLabel(soundness: SoundnessDirection): string {
    switch (soundness) {
        case "Exact":
            return "exact";
        case "OverApproximating":
            return "over-approximating";
        case "UnderApproximating":
            return "under-approximating";
    }
}

export function witnessValidationStatusOf(result: WitnessValidationResult | null): WitnessValidationStatus {
    switch (result?.status) {
        case WitnessValidationStatus.Valid:
        case WitnessValidationStatus.Invalid:
        case WitnessValidationStatus.Inconclusive:
        case WitnessValidationStatus.Timeout:
        case WitnessValidationStatus.Cancelled:
            return result.status;
        default:
            return WitnessValidationStatus.Errored;
    }
}
