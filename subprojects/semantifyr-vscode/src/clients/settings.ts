/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { commands, type ExtensionContext, window, workspace } from "vscode";
import type { LanguageClient } from "vscode-languageclient/node";
import type { ArtifactsLocation, ServerSettings, SettingsOptions, ThetaExecutor } from "@semantifyr/editor-common";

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

export function registerSettingPickers(context: ExtensionContext, client: LanguageClient) {
    const pick = async (setting: string, title: string, optionsOf: (options: SettingsOptions) => string[]) => {
        const options = await client.sendRequest<SettingsOptions>("semantifyr/settings/options");
        const picked = await window.showQuickPick(optionsOf(options), { title });
        if (picked !== undefined) {
            await workspace.getConfiguration("semantifyr").update(setting, picked);
        }
    };
    context.subscriptions.push(
        commands.registerCommand("semantifyr.optimization.selectLevel", async () => {
            await pick("optimization.level", "Optimization level", (options) => {
                return options.optimizationLevels;
            });
        }),
        commands.registerCommand("semantifyr.artifacts.selectPreset", async () => {
            await pick("artifacts.preset", "Artifact preset", (options) => {
                return options.artifactPresets;
            });
        }),
    );
}
