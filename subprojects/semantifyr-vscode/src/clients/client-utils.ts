/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { commands, Uri, ViewColumn, window, workspace } from "vscode";
import * as net from "net";
import { spawn } from "child_process";
import { LanguageClient, type LanguageClientOptions, type Middleware, type ServerOptions, type StreamInfo } from "vscode-languageclient/node";
import { DidChangeConfigurationNotification } from "vscode-languageclient";
import { readSemantifyrPayload } from "./settings.js";

const SERVER_NAMES: Readonly<Record<string, string>> = {
    oxsts: "Semantifyr Language Server",
    gamma: "Gamma Language Server",
};

function serverNameOf(language: string): string {
    return SERVER_NAMES[language] ?? `${language} language server`;
}

const middleware: Middleware = {
    window: {
        showDocument: async (params) => {
            await window.showTextDocument(Uri.parse(params.uri), { viewColumn: ViewColumn.Beside, preview: false });
            await commands.executeCommand("workbench.action.files.setActiveEditorReadonlyInSession");
            return { success: true };
        },
    },
};

function buildClientOptions(language: string): LanguageClientOptions {
    return {
        documentSelector: [{ scheme: "file", language: language }],
        synchronize: {
            fileEvents: workspace.createFileSystemWatcher("**"),
        },
        initializationOptions: readSemantifyrPayload(),
        middleware,
    };
}

export function registerSemantifyrSettingsSync(client: LanguageClient) {
    const send = async () => {
        await client.sendNotification(DidChangeConfigurationNotification.type, {
            settings: readSemantifyrPayload(),
        });
    };
    void send();
    const subscription = workspace.onDidChangeConfiguration(async (event) => {
        if (event.affectsConfiguration("semantifyr")) {
            await send();
        }
    });
    return subscription;
}

export function createRemoteLspClient(port: number, language: string): LanguageClient {
    const serverOptions: ServerOptions = () => {
        return new Promise((resolve, reject) => {
            const socket = net.connect(port, "127.0.0.1", () => {
                resolve({
                    reader: socket,
                    writer: socket,
                });
            });
            socket.on("error", (err) => {
                reject(err);
            });
        });
    };

    return new LanguageClient(
        `${language}LSP`,
        serverNameOf(language),
        serverOptions,
        buildClientOptions(language)
    );
}

export function createLspClient(lspExecutable: string, language: string): LanguageClient {
    const serverOptions: ServerOptions = () => new Promise<StreamInfo>((resolve, reject) => {
        const server = net.createServer((socket) => {
            resolve({ reader: socket, writer: socket });
        });
        server.on("error", reject);
        server.listen(0, "127.0.0.1", () => {
            const address = server.address();
            if (address === null || typeof address === "string") {
                reject(new Error(`Failed to obtain a port for the socket of the ${serverNameOf(language)}`));
                return;
            }
            const port = address.port;
            // Node runs a .bat only through the shell, which splits an unquoted path at its spaces
            const windows = process.platform === "win32";
            const socketArgument = `--socket=${String(port)}`;
            const child = windows ? spawn(`"${lspExecutable}" ${socketArgument}`, {
                shell: true,
                stdio: ["ignore", "inherit", "inherit"],
            }) : spawn(lspExecutable, [socketArgument], {
                shell: false,
                stdio: ["ignore", "inherit", "inherit"],
            });
            child.on("error", reject);
            child.on("exit", (code) => {
                server.close();
                reject(new Error(`The ${serverNameOf(language)} exited with code ${String(code)} before connecting`));
            });
        });
    });

    return new LanguageClient(
        `${language}LSP`,
        serverNameOf(language),
        serverOptions,
        buildClientOptions(language)
    );
}
