/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

// @ts-check
import { spawn, spawnSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readdirSync, rmSync, writeFileSync } from 'node:fs';
import net from 'node:net';
import os from 'node:os';
import path from 'node:path';
import { setTimeout as delay } from 'node:timers/promises';
import { fileURLToPath } from 'node:url';
import * as esbuild from 'esbuild';
import { downloadAndUnzipVSCode, resolveCliPathFromVSCodeExecutablePath } from '@vscode/test-electron';
import packageJson from '../../package.json' with { type: 'json' };

const vsix = process.env.SEMANTIFYR_VSIX;
if (!vsix) {
    throw new Error('SEMANTIFYR_VSIX names no packed extension');
}

const testDirectory = fileURLToPath(new URL('../../.vscode-test', import.meta.url));
const suite = path.join(testDirectory, 'suite.cjs');
const extensionsDirectory = path.join(testDirectory, 'extensions');
const version = packageJson.engines.vscode.replace('^', '');

await esbuild.build({
    entryPoints: [fileURLToPath(new URL('suite.ts', import.meta.url))],
    outfile: suite,
    bundle: true,
    external: ['vscode'],
    format: 'cjs',
    platform: 'node',
    target: 'ES2023',
});

const harness = path.join(testDirectory, 'harness');
mkdirSync(harness, { recursive: true });
writeFileSync(path.join(harness, 'package.json'), JSON.stringify({
    name: 'semantifyr-end-to-end',
    publisher: 'ftsrg',
    version: '0.0.0',
    engines: packageJson.engines,
}));

const workspace = mkdtempSync(path.join(os.tmpdir(), 'semantifyr-vscode-'));
// macOS caps a socket path at 103 characters, and VS Code puts its IPC socket in the user data directory
const userDataDirectory = mkdtempSync(path.join(os.tmpdir(), 'semantifyr-user-data-'));
copyFileSync(fileURLToPath(new URL('../../../../oxsts-test-models/smoke/smoke.semantifyr', import.meta.url)), path.join(workspace, 'smoke.semantifyr'));

// keeps the window off a desktop session, and a VS Code terminal would run Electron as plain Node
delete process.env.DISPLAY;
delete process.env.WAYLAND_DISPLAY;
delete process.env.ELECTRON_RUN_AS_NODE;

rmSync(extensionsDirectory, { recursive: true, force: true });

const LAUNCHER_TIME_MS = 60 * 1000;
const PROCESS_TREE_TIME_MS = 30 * 1000;
const KILLED_TREE_TIME_MS = 5 * 1000;
const windows = process.platform === 'win32';

function firstJavaOnPath() {
    const found = spawnSync(process.platform === 'win32' ? 'where' : 'which', ['java'], { encoding: 'utf8' });
    const first = found.stdout.split(/\r?\n/)[0];
    return first === undefined || first === '' ? '(none)' : first;
}

async function describeLauncher() {
    console.error('---- the installed language server launcher, started by the harness ----');
    console.error(`JAVA_HOME: ${process.env.JAVA_HOME ?? '(not set)'}`);
    console.error(`java on the path: ${firstJavaOnPath()}`);
    if (process.platform !== 'win32') {
        const login = spawnSync(process.env.SHELL ?? '/bin/sh', ['-ilc', 'echo "JAVA_HOME=$JAVA_HOME"; command -v java; java -version 2>&1'], { encoding: 'utf8', timeout: 30_000 });
        console.error(`in a login shell: ${`${login.stdout}${login.stderr}`.trim()}`);
    }
    const installed =existsSync(extensionsDirectory) ? readdirSync(extensionsDirectory).find((name) => {
        return name.startsWith('ftsrg.semantifyr-');
    }) : undefined;
    const launcher = installed === undefined ? null : path.join(extensionsDirectory, installed, 'bin', 'oxsts.lang.ide', 'bin', `oxsts.lang.ide${windows ? '.bat' : ''}`);
    if (launcher === null || !existsSync(launcher)) {
        console.error(`no launcher at ${launcher ?? `an installed extension under ${extensionsDirectory}`}`);
        return;
    }
    const server = net.createServer();
    await new Promise((resolve) => {
        server.listen(0, '127.0.0.1', () => {
            resolve(undefined);
        });
    });
    const address = server.address();
    const port = address !== null && typeof address === 'object' ? address.port : 0;
    console.error(`launcher: ${launcher} --socket=${String(port)}`);
    const child = spawn(windows ? `"${launcher}"` : launcher, [`--socket=${String(port)}`], {
        shell: windows,
        stdio: ['ignore', 'pipe', 'pipe'],
    });
    let output = '';
    let errors = '';
    child.stdout.on('data', (chunk) => {
        output += String(chunk);
    });
    child.stderr.on('data', (chunk) => {
        errors += String(chunk);
    });
    /** @type {string} */
    const outcome = await new Promise((resolve) => {
        const timer = setTimeout(() => {
            resolve(`still running after ${String(LAUNCHER_TIME_MS / 1000)} s`);
        }, LAUNCHER_TIME_MS);
        server.on('connection', (socket) => {
            clearTimeout(timer);
            socket.destroy();
            resolve('connected to the harness');
        });
        child.on('error', (error) => {
            clearTimeout(timer);
            resolve(`could not start: ${error.message}`);
        });
        child.on('exit', (code, signal) => {
            clearTimeout(timer);
            resolve(`exited with code ${String(code)}${signal === null ? '' : ` on ${signal}`}`);
        });
    });
    if (windows && child.pid !== undefined) {
        spawnSync('taskkill', ['/pid', String(child.pid), '/T', '/F']);
    } else {
        child.kill();
    }
    server.close();
    console.error(`outcome: ${outcome}`);
    console.error(`---- standard output ----\n${output}`);
    console.error(`---- standard error ----\n${errors}`);
}

/**
 * @param {number} root
 * @returns {{ pid: string, name: string }[]}
 */
function processTreeOf(root) {
    if (!windows) {
        const listing = spawnSync('ps', ['-A', '-o', 'pid=,pgid=,args='], { encoding: 'utf8' });
        return listing.stdout.split('\n').map((line) => {
            return /^(\d+)\s+(\d+)\s+(.*)$/.exec(line.trim()) ?? [];
        }).filter(([, , group, name]) => {
            // the crashpad handler leaves the process group, but runs from the downloaded installation
            return group === String(root) || name?.startsWith(testDirectory);
        }).map(([, pid, , name]) => {
            return { pid: String(pid), name: String(name) };
        });
    }
    const listing = spawnSync('powershell', ['-NoProfile', '-Command', 'Get-CimInstance Win32_Process | ForEach-Object { "$($_.ProcessId) $($_.ParentProcessId) $($_.Name)" }'], { encoding: 'utf8' });
    const processes = listing.stdout.split(/\r?\n/).map((line) => {
        return line.trim().split(' ');
    });
    // Windows does not reparent: a child keeps its parent's pid after the parent exits
    const tree = new Set([String(root)]);
    for (let size = 0; size !== tree.size;) {
        size = tree.size;
        for (const [pid, parent] of processes) {
            if (pid !== undefined && parent !== undefined && tree.has(parent)) {
                tree.add(pid);
            }
        }
    }
    return processes.filter(([pid]) => {
        return pid !== undefined && tree.has(pid);
    }).map(([pid, , ...name]) => {
        return { pid: String(pid), name: name.join(' ') };
    });
}

/**
 * @param {number} root
 * @param {number} timeMs
 */
async function awaitProcessTree(root, timeMs) {
    const deadline = Date.now() + timeMs;
    let survivors = processTreeOf(root);
    while (survivors.length > 0 && Date.now() < deadline) {
        await delay(500);
        survivors = processTreeOf(root);
    }
    return survivors;
}

/**
 * @param {string} command
 * @param {string[]} args
 */
async function runVSCode(command, args) {
    if (interruption !== undefined) {
        throw new Error(`interrupted by ${interruption}`);
    }
    const shell = windows && command.endsWith('.cmd');
    const child = spawn(shell ? `"${command}"` : command, shell ? args.map((arg) => {
        return `"${arg}"`;
    }) : args, {
        stdio: 'inherit',
        shell,
        detached: !windows,
    });
    running = child.pid;
    /** @type {number | string | null} */
    const outcome = await new Promise((resolve, reject) => {
        child.on('error', reject);
        child.on('exit', (code, signal) => {
            resolve(code ?? signal);
        });
    });
    const root = child.pid ?? 0;
    // helpers such as the agent host can outlive the main process and hold files in the user data directory
    const survivors = await awaitProcessTree(root, PROCESS_TREE_TIME_MS);
    if (survivors.length > 0) {
        console.error(`still running ${String(PROCESS_TREE_TIME_MS / 1000)} s after VS Code exited, killed: ${survivors.map(({ pid, name }) => {
            return `${pid} ${name}`;
        }).join(', ')}`);
        const pids = survivors.map(({ pid }) => {
            return pid;
        });
        if (windows) {
            spawnSync('taskkill', ['/F', ...pids.flatMap((pid) => {
                return ['/PID', pid];
            })]);
        } else {
            spawnSync('kill', ['-KILL', ...pids]);
        }
        await awaitProcessTree(root, KILLED_TREE_TIME_MS);
    }
    running = undefined;
    if (outcome !== 0) {
        throw new Error(`${command} exited with ${String(outcome)}`);
    }
}

/** @type {NodeJS.Signals | undefined} */
let interruption;
/** @type {number | undefined} */
let running;
for (const signal of /** @type {const} */ ([
    'SIGINT',
    'SIGTERM',
])) {
    process.on(signal, () => {
        interruption = signal;
        if (running === undefined) {
            return;
        }
        if (windows) {
            spawnSync('taskkill', ['/T', '/PID', String(running)]);
        } else {
            spawnSync('kill', [`-${signal.slice(3)}`, '--', `-${String(running)}`]);
        }
    });
}

try {
    const executable = await downloadAndUnzipVSCode({ version, cachePath: testDirectory });
    await runVSCode(resolveCliPathFromVSCodeExecutablePath(executable), [
        '--install-extension', vsix,
        '--user-data-dir', userDataDirectory,
        '--extensions-dir', extensionsDirectory,
    ]);
    try {
        await runVSCode(executable, [
            workspace,
            '--disable-workspace-trust',
            '--disable-gpu',
            '--disable-gpu-sandbox',
            '--no-sandbox',
            '--ozone-platform=headless',
            '--force-disable-user-env',
            '--disable-updates',
            '--skip-welcome',
            '--skip-release-notes',
            '--no-cached-data',
            '--user-data-dir', userDataDirectory,
            '--extensions-dir', extensionsDirectory,
            `--extensionDevelopmentPath=${harness}`,
            `--extensionTestsPath=${suite}`,
        ]);
    } catch (error) {
        if (interruption === undefined) {
            await describeLauncher();
        }
        throw error;
    }
} finally {
    rmSync(workspace, { recursive: true, force: true });
    rmSync(userDataDirectory, { recursive: true, force: true });
    if (interruption !== undefined) {
        process.exit(128 + os.constants.signals[interruption]);
    }
}
