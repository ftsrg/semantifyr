/*
 * SPDX-FileCopyrightText: 2025-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import vscode, { commands, type ExtensionContext, Location, Position, Range } from "vscode";
import path from "path";
import type { LanguageClient } from "vscode-languageclient/node";
import type { NavigateToParams } from "@semantifyr/editor-common";
import { createRemoteLspClient, createLspClient, registerSemantifyrSettingsSync } from "./client-utils.js";
import { executablePostfix } from "../runner-utils.js";
import { VerificationTestController } from "./verification-test-controller.js";
import { registerChoosePortfolioCommand } from "./choose-portfolio.js";
import type { WitnessView } from "../witness.js";

let client: LanguageClient;

export async function startOxstsClient(context: ExtensionContext, witnesses: WitnessView) {
    const oxstsIdeExecutable = path.join(context.extensionPath, 'bin', 'oxsts.lang.ide', 'bin', `oxsts.lang.ide${executablePostfix}`);

    if (process.env.DEBUG_OXSTS_LSP) {
        const port = Number(process.env.DEBUG_OXSTS_LSP)
        client = createRemoteLspClient(port, "oxsts");
    } else {
        client = createLspClient(oxstsIdeExecutable, "oxsts");
    }

    client.onNotification('workspace/navigateTo', (params: NavigateToParams) => {
        void navigateToLocation(params.locations);
    });

    await client.start();

    const settingsSubscription = registerSemantifyrSettingsSync(client);
    context.subscriptions.push(settingsSubscription);
    context.subscriptions.push(registerChoosePortfolioCommand(client));

    const oxstsTestController = new VerificationTestController(client, {
        languageId: 'oxsts',
        fileGlob: '**/*.{semantifyr,sem,oxsts}',
        controllerId: 'oxsts.verification',
        controllerLabel: 'Semantifyr Verification Cases',
        discoverCommand: 'oxsts.case.discover',
        verifyCommand: 'oxsts.case.verify',
        validateWitnessCommand: 'oxsts.case.validateWitness',
    }, witnesses);
    oxstsTestController.registerTestProvider(context);
    await oxstsTestController.refreshWorkspaceTests();
}

export async function stopOxstsClient() {
    await client.stop();
}

async function navigateToLocation(locations: NavigateToParams["locations"]) {
    const firstLocation = locations[0];
    if (!firstLocation) {
        return;
    }

    const actualLocations = locations.map(location => {
        const uri = vscode.Uri.parse(location.uri);
        const range = new Range(
            new Position(location.range.start.line, location.range.start.character),
            new Position(location.range.end.line, location.range.end.character),
        )
        return new Location(uri, range);
    });

    let editor = vscode.window.activeTextEditor;
    if (editor === undefined) {
        const doc = await vscode.workspace.openTextDocument(vscode.Uri.parse(firstLocation.uri));
        editor = await vscode.window.showTextDocument(doc);
    }

    const currentUri = editor.document.uri;
    const currentPosition = editor.selection.start;

    await commands.executeCommand('editor.action.goToLocations', currentUri, currentPosition, actualLocations, "peek");
}
