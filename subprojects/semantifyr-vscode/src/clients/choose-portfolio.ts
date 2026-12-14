/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import vscode, { ConfigurationTarget, type Disposable, type QuickPickItem } from "vscode";
import type { LanguageClient } from "vscode-languageclient/node";
import { type PortfolioInfo, requestPortfolios } from "@semantifyr/editor-common";
import { readSemantifyrSettings } from "./settings.js";

interface PortfolioItem extends QuickPickItem {
    portfolioId: string;
}

function itemOf(portfolio: PortfolioInfo): PortfolioItem {
    const unavailable = portfolio.unavailable === null ? [] : [`Unavailable: ${portfolio.unavailable.reason}`];
    return {
        label: portfolio.id,
        description: portfolio.displayName,
        detail: [portfolio.description, ...unavailable].join(" "),
        portfolioId: portfolio.id,
    };
}

async function choosePortfolio(client: LanguageClient) {
    const configuration = vscode.workspace.getConfiguration("semantifyr");
    const { portfolios, defaultPortfolio } = await requestPortfolios(client);
    const chosen = readSemantifyrSettings().portfolio;
    const picked = await vscode.window.showQuickPick(portfolios.map(itemOf), {
        title: "Choose Portfolio",
        placeHolder: `Now ${chosen === undefined || chosen === "" ? defaultPortfolio : chosen}`,
        matchOnDescription: true,
        matchOnDetail: true,
    });
    if (picked === undefined) {
        return;
    }
    // a global value would stay hidden behind one the workspace sets
    const target = configuration.inspect("portfolio")?.workspaceValue === undefined ? ConfigurationTarget.Global : ConfigurationTarget.Workspace;
    await configuration.update("portfolio", picked.portfolioId, target);
}

export function registerChoosePortfolioCommand(client: LanguageClient): Disposable {
    return vscode.commands.registerCommand("semantifyr.portfolio.choose", async () => {
        await choosePortfolio(client);
    });
}
