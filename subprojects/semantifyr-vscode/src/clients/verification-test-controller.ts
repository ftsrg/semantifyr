/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import vscode, { type CancellationToken, type ExtensionContext, Location, Position, Range, RelativePattern, type TestController, type TestItem, TestMessage, TestRunProfileKind, type TestRun, type TestRunRequest, type TextDocument, type TextDocumentChangeEvent, type Uri, type WorkspaceFolder, type WorkspaceFoldersChangeEvent } from "vscode";
import type { LanguageClient } from "vscode-languageclient/node";
import {
    caseOutcomeOf,
    discoverVerificationCases,
    installHintsOf,
    requestPortfolios,
    validateWitness,
    type VerificationCaseLocation,
    type VerificationCaseResult,
    verifyCase,
    VerificationStatus,
    type VerificationCaseSpecification,
    type WitnessValidationResult,
    WitnessValidationStatus,
    witnessValidationLocation,
} from "@semantifyr/editor-common";
import { renderValidation, validatableWitnessMessageContext, witnessMessageContext, type WitnessValidator, type WitnessView } from "../witness.js";
import { readVerificationSettings } from "./settings.js";

export interface VerificationTestControllerConfig {
    languageId: string;
    fileGlob: string;
    controllerId: string;
    controllerLabel: string;
    discoverCommand: string;
    verifyCommand: string;
    validateWitnessCommand?: string;
    validateWitnessByCase?: boolean;
}

const rediscoveryDelayMs = 500;

const decidedValidations: ReadonlySet<WitnessValidationStatus> = new Set([
    WitnessValidationStatus.Valid,
    WitnessValidationStatus.Invalid,
    WitnessValidationStatus.Cancelled,
]);

export class VerificationTestController {

    protected readonly client: LanguageClient;
    protected readonly config: VerificationTestControllerConfig;
    protected readonly witnesses: WitnessView;
    protected controller!: TestController;
    protected readonly scheduledDiscoveries = new Map<string, { uri: Uri; timer: ReturnType<typeof setTimeout> }>();
    protected readonly runningDiscoveries = new Set<Promise<void>>();

    constructor(client: LanguageClient, config: VerificationTestControllerConfig, witnesses: WitnessView) {
        this.client = client;
        this.config = config;
        this.witnesses = witnesses;
    }

    registerTestProvider(context: ExtensionContext) {
        this.controller = vscode.tests.createTestController(this.config.controllerId, this.config.controllerLabel);
        context.subscriptions.push(this.controller);

        this.controller.resolveHandler = async (item) => {
            if (!item) {
                await this.refreshWorkspaceTests();
            } else if (item.uri) {
                const doc = await vscode.workspace.openTextDocument(item.uri);
                await this.refreshDocumentTests(doc);
            }
        };
        this.controller.refreshHandler = async () => {
            await this.refreshWorkspaceTests();
        };

        const runProfile = this.controller.createRunProfile(
            'Run',
            TestRunProfileKind.Run,
            async (request, token) => { await this.runTests(request, token); },
            true
        );
        context.subscriptions.push(runProfile);

        const watcher = vscode.workspace.createFileSystemWatcher(this.config.fileGlob);
        watcher.onDidChange(async (uri) => { await this.refreshDocumentUriTests(uri); });
        watcher.onDidCreate(async (uri) => { await this.refreshDocumentUriTests(uri); });
        watcher.onDidDelete((uri) => { this.controller.items.delete(uri.toString()); });

        context.subscriptions.push(
            vscode.workspace.onDidChangeWorkspaceFolders(async (event) => { await this.updateWorkspaceTests(event); }),
            vscode.workspace.onDidOpenTextDocument(async (document) => { await this.refreshDocumentTests(document); }),
            vscode.workspace.onDidChangeTextDocument((event) => { this.scheduleDocumentTests(event); }),
            vscode.workspace.onDidRenameFiles(async (event) => {
                for (const file of event.files) {
                    this.controller.items.delete(file.oldUri.toString());
                    await this.refreshDocumentUriTests(file.newUri);
                }
            }),
            { dispose: () => { this.cancelScheduledDiscoveries(); } },
        );
    }

    protected scheduleDocumentTests(event: TextDocumentChangeEvent) {
        const document = event.document;
        if (document.languageId !== this.config.languageId) {
            return;
        }
        const key = document.uri.toString();
        clearTimeout(this.scheduledDiscoveries.get(key)?.timer);
        const timer = setTimeout(() => {
            this.scheduledDiscoveries.delete(key);
            this.trackDiscovery(document.uri);
        }, rediscoveryDelayMs);
        this.scheduledDiscoveries.set(key, { uri: document.uri, timer });
    }

    protected trackDiscovery(uri: Uri) {
        const discovery = this.refreshDocumentUriTests(uri).finally(() => {
            this.runningDiscoveries.delete(discovery);
        });
        this.runningDiscoveries.add(discovery);
    }

    protected cancelScheduledDiscoveries() {
        for (const scheduled of this.scheduledDiscoveries.values()) {
            clearTimeout(scheduled.timer);
        }
        this.scheduledDiscoveries.clear();
    }

    protected async flushDiscoveries() {
        const uris = [...this.scheduledDiscoveries.values()].map((scheduled) => {
            return scheduled.uri;
        });
        this.cancelScheduledDiscoveries();
        for (const uri of uris) {
            this.trackDiscovery(uri);
        }
        await Promise.allSettled(this.runningDiscoveries);
    }

    protected isDiscovered(testItem: TestItem): boolean {
        if (!testItem.uri) {
            return false;
        }
        const documentTestItem = this.controller.items.get(testItem.uri.toString());
        return documentTestItem === testItem || documentTestItem?.children.get(testItem.id) === testItem;
    }

    public async refreshWorkspaceTests() {
        const uris = await vscode.workspace.findFiles(this.config.fileGlob);
        await this.refreshDocumentsUri(uris);
    }

    protected async updateWorkspaceTests(changeEvent: WorkspaceFoldersChangeEvent) {
        for (const removed of changeEvent.removed) {
            await this.forgetFolderTests(removed);
        }
        for (const added of changeEvent.added) {
            await this.discoverFolderTests(added);
        }
    }

    protected async forgetFolderTests(folder: WorkspaceFolder) {
        const uris = await vscode.workspace.findFiles(new RelativePattern(folder, this.config.fileGlob));
        this.forgetDocumentsUri(uris);
    }

    protected async discoverFolderTests(folder: WorkspaceFolder) {
        const uris = await vscode.workspace.findFiles(new RelativePattern(folder, this.config.fileGlob));
        await this.refreshDocumentsUri(uris);
    }

    protected forgetDocumentsUri(uris: readonly Uri[]) {
        for (const uri of uris) {
            this.controller.items.delete(uri.toString());
        }
    }

    protected async refreshDocumentsUri(uris: readonly Uri[]) {
        for (const uri of uris) {
            await this.refreshDocumentUriTests(uri);
        }
    }

    protected async refreshDocumentTests(doc: TextDocument) {
        if (doc.languageId !== this.config.languageId) {
            return;
        }
        await this.refreshDocumentUriTests(doc.uri);
    }

    protected async refreshDocumentUriTests(uri: Uri) {
        const documentTestItem = this.getDocumentTestItem(uri);

        const verificationCases = await discoverVerificationCases(this.client, this.config.discoverCommand, uri.toString());

        const seen = new Set<string>();

        for (const verificationCase of verificationCases) {
            seen.add(verificationCase.id);
            const caseTestItem = this.getCaseTestItem(documentTestItem, verificationCase);
            caseTestItem.range = new Range(
                new Position(verificationCase.location.range.start.line, verificationCase.location.range.start.character),
                new Position(verificationCase.location.range.end.line, verificationCase.location.range.end.character)
            );
        }

        for (const [id] of documentTestItem.children) {
            if (!seen.has(id)) {
                documentTestItem.children.delete(id);
            }
        }

        if (documentTestItem.children.size === 0) {
            this.controller.items.delete(uri.toString());
        }
    }

    protected getDocumentTestItem(uri: Uri): TestItem {
        let fileItem = this.controller.items.get(uri.toString());
        if (!fileItem) {
            fileItem = this.controller.createTestItem(uri.toString(), uri.path.split('/').pop() ?? uri.toString(), uri);
            fileItem.range = new Range(new Position(0, 0), new Position(0, 0));
            fileItem.canResolveChildren = true;
            this.controller.items.add(fileItem);
        }
        return fileItem;
    }

    protected getCaseTestItem(documentTestItem: TestItem, verificationCase: VerificationCaseSpecification): TestItem {
        let testItem = documentTestItem.children.get(verificationCase.id);
        if (!testItem) {
            testItem = this.controller.createTestItem(verificationCase.id, verificationCase.label, documentTestItem.uri);
            documentTestItem.children.add(testItem);
        }
        return testItem;
    }

    protected async runTests(request: TestRunRequest, token: CancellationToken) {
        await this.flushDiscoveries();

        const run = this.controller.createTestRun(request);
        const testItems: TestItem[] = [];

        const add = (testItem: TestItem) => {
            if (request.exclude?.includes(testItem)) {
                return;
            }
            if (!this.isDiscovered(testItem)) {
                run.skipped(testItem);
                return;
            }
            if (testItem.children.size === 0) {
                run.enqueued(testItem);
                testItems.push(testItem);
            } else {
                testItem.children.forEach(add);
            }
        };

        if (request.include) {
            request.include.forEach(add);
        } else {
            this.controller.items.forEach(add);
        }

        for (const testItem of testItems) {
            if (token.isCancellationRequested) {
                run.skipped(testItem);
            } else {
                await this.runTest(run, testItem, token);
            }
        }

        run.end();
    }

    protected async runTest(run: TestRun, testItem: TestItem, token: CancellationToken) {
        run.started(testItem);

        if (!testItem.range || !testItem.uri) {
            run.skipped(testItem);
            return;
        }
        const range = testItem.range;
        const location: VerificationCaseLocation = {
            uri: testItem.uri.toString(),
            range: {
                start: { line: range.start.line, character: range.start.character },
                end: { line: range.end.line, character: range.end.character },
            },
        };

        try {
            const result = await verifyCase(this.client, this.config.verifyCommand, location, { token });

            if (result === null) {
                run.errored(testItem, new TestMessage('The language server returned no result'));
                return;
            }

            const validator = this.witnessValidator(location, result);
            this.witnesses.record(testItem, result, validator);
            const validation = validator && readVerificationSettings().autoValidate ? await this.witnesses.autoValidate(testItem, token) : undefined;
            const validationLine = validation === undefined ? undefined : `Validation: ${renderValidation(validation)}`;

            const outcome = caseOutcomeOf(result);
            switch (outcome.status) {
                case VerificationStatus.Passed:
                    for (const line of [outcome.message, validationLine]) {
                        if (line) {
                            run.appendOutput(`${line}\r\n`, new Location(testItem.uri, range), testItem);
                        }
                    }
                    run.passed(testItem);
                    break;
                case VerificationStatus.Failed: {
                    const message = new TestMessage([outcome.message ?? 'Failed', validationLine].filter((line) => line !== undefined).join('\n'));
                    message.location = new Location(testItem.uri, range);
                    if (result.report?.trace) {
                        message.contextValue = validator ? validatableWitnessMessageContext : witnessMessageContext;
                    }
                    run.failed(testItem, message);
                    break;
                }
                case VerificationStatus.Inconclusive:
                    run.errored(testItem, await this.messageWithInstallHints(`Inconclusive: ${outcome.message ?? 'no message'}`, outcome.portfolioId));
                    break;
                case VerificationStatus.Timeout:
                    run.errored(testItem, await this.messageWithInstallHints(`Timed out: ${outcome.message ?? 'no message'}`, outcome.portfolioId));
                    break;
                case VerificationStatus.Cancelled:
                    run.skipped(testItem);
                    break;
                case VerificationStatus.NotSupported:
                    run.errored(testItem, await this.messageWithInstallHints(`Not supported by the chosen portfolio: ${outcome.message ?? 'no message'}`, outcome.portfolioId));
                    break;
                case VerificationStatus.Errored:
                default:
                    run.errored(testItem, await this.messageWithInstallHints(outcome.message ?? 'Test run failed', outcome.portfolioId));
                    break;
            }
        } catch (e: unknown) {
            if (token.isCancellationRequested) {
                run.skipped(testItem);
            } else {
                run.errored(testItem, new TestMessage(e instanceof Error ? e.message : 'Test run failed'));
            }
        }
    }

    private async installHints(portfolioId: string | null): Promise<string[]> {
        const { portfolios } = await requestPortfolios(this.client);
        return installHintsOf(portfolios, portfolioId);
    }

    protected async messageWithInstallHints(text: string, portfolioId: string | null): Promise<TestMessage> {
        return new TestMessage([text, ...await this.installHints(portfolioId)].join('\n'));
    }

    private async withInstallHints(validation: WitnessValidationResult | null): Promise<WitnessValidationResult | null> {
        if (validation === null || decidedValidations.has(validation.status)) {
            return validation;
        }
        const hints = await this.installHints(validation.portfolioId);
        if (hints.length === 0) {
            return validation;
        }
        return { ...validation, message: [...(validation.message === null ? [] : [validation.message]), ...hints].join('\n') };
    }

    protected witnessValidator(caseLocation: VerificationCaseLocation, result: VerificationCaseResult): WitnessValidator | undefined {
        const command = this.config.validateWitnessCommand;
        const witnessUri = result.witnessUri;
        if (command === undefined || !witnessUri) {
            return undefined;
        }
        const location = witnessValidationLocation(caseLocation, witnessUri, this.config.validateWitnessByCase ?? false);
        return async (token) => {
            const portfolio = readVerificationSettings().validationPortfolio;
            return await this.withInstallHints(await validateWitness(this.client, command, location, { token, ...(portfolio === undefined ? {} : { portfolio }) }));
        };
    }
}
