/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { workspace } from "vscode";
import type { ArtifactsLocation, ServerSettings, ThetaExecutor } from "@semantifyr/editor-common";

export function readSemantifyrSettings(): ServerSettings {
    const config = workspace.getConfiguration("semantifyr");
    return {
        portfolio: config.get<string>("portfolio"),
        timeoutSeconds: config.get<number>("timeoutSeconds"),
        theta: {
            executor: config.get<ThetaExecutor>("theta.executor"),
            dockerImage: config.get<string>("theta.dockerImage"),
        },
        artifacts: {
            location: config.get<ArtifactsLocation>("artifacts.location"),
            preset: config.get<string>("artifacts.preset"),
        },
        optimization: {
            level: config.get<string>("optimization.level"),
        },
    };
}

interface VerificationSettings {
    autoValidate: boolean | undefined;
    validationPortfolio: string | undefined;
}

export function readVerificationSettings(): VerificationSettings {
    const config = workspace.getConfiguration("semantifyr");
    const validationPortfolio = config.get<string>("verification.validationPortfolio");
    return {
        autoValidate: config.get<boolean>("verification.autoValidate"),
        validationPortfolio: validationPortfolio === "" ? undefined : validationPortfolio,
    };
}

export function readSemantifyrPayload(): { semantifyr: ServerSettings } {
    return { semantifyr: readSemantifyrSettings() };
}
