/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect, it, vi } from 'vitest'
import { type ReportVerdict, STATUS_OF_VERDICT, type VerificationCaseSpecification } from '@semantifyr/editor-common'

import { reportOf } from '../fixtures/reports'
import { sampleReport } from '../fixtures/verification-results'

import { editorColorsFrom, toHexColor } from '../../lib/session/editorTheme'
import { isLibraryFileUri, libraryUriOf, serverUriOfLibrary } from '../../lib/session/readOnlyDocuments'
import { connectionConnected, connectionLost, INITIAL_CONNECTION } from '../../lib/stores/connection'
import { finishStep, initializationOf, InitializationSteps, startStep } from '../../lib/stores/initialization'
import { createDemandStore } from '../../lib/stores/store'
import type { VerificationCaseState, VerificationState } from '../../lib/verification/state'
import { caseRowOf, countsOf, countsPhrase } from '../../lib/workspace/caseRows'
import { connectionView } from '../../lib/workspace/connectionView'
import { createDocumentTabs } from '../../lib/workspace/documentTabs'
import { libraryTabOf } from '../../lib/workspace/libraryTabs'
import { portfolioChoices } from '../../lib/workspace/portfolioChoices'
import { CLOSING_LINE_MS, runningTimeOf, shellStatus, stepTimeText, type ShellStatusInput } from '../../lib/workspace/shellStatus'
import { CASE_MESSAGES } from '../../texts'

vi.mock('vscode', () => {
  return {}
})

vi.mock('../../lib/session/monaco', () => {
  return {}
})

function caseAt(id: string, line: number): VerificationCaseSpecification {
  return {
    id: `example::${id}`,
    label: `example::${id}`,
    location: { uri: 'file:///workspace/snippet.semantifyr', range: { start: { line, character: 0 }, end: { line, character: 1 } } },
  }
}

function result(id: string, status: VerificationCaseState['status'], extra: Partial<VerificationCaseState> = {}): VerificationCaseState {
  const verdict = Object.entries(STATUS_OF_VERDICT).find(([, statusOfVerdict]) => {
    return statusOfVerdict === status
  })?.[0] as ReportVerdict | undefined
  const state: VerificationCaseState = { caseInfo: caseAt(id, 1), status, resultStatus: status, ...extra }
  if (verdict === undefined || extra.report !== undefined) {
    return state
  }
  return { ...state, report: reportOf({ verdict, backendId: 'theta', seconds: 2.9 }) }
}

function statusInput(): ShellStatusInput {
  return {
    catalog: 'ready',
    languageName: 'SysML v2',
    connection: connectionConnected(INITIAL_CONNECTION, 0),
    initialization: READY,
    verification: { phase: 'idle', discovery: 'discovered', cases: [] },
    timing: null,
    queued: null,
    blockedErrors: null,
    now: 10_000,
  }
}

const STEPS = initializationOf([
  InitializationSteps.connect,
  InitializationSteps.initialize,
  InitializationSteps.cases,
])

const CASES_KNOWN = startStep(finishStep(finishStep(STEPS, InitializationSteps.connect.id, 0), InitializationSteps.cases.id, 0), InitializationSteps.initialize.id, 0)

const READY = finishStep(CASES_KNOWN, InitializationSteps.initialize.id, 0)

const FINDING_CASES = startStep(startStep(finishStep(STEPS, InitializationSteps.connect.id, 0), InitializationSteps.initialize.id, 0), InitializationSteps.cases.id, 0)

function statusOf(input: Partial<ShellStatusInput>): string {
  return shellStatus({ ...statusInput(), ...input }).text
}

function saying(...parts: string[]): unknown {
  return expect.stringMatching(new RegExp(parts.map((part) => {
    return part.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  }).join('.*'), 'i'))
}

function secondsIn(text: string): string[] {
  return text.match(/\d+(?:\.\d+)? s\b/g) ?? []
}

describe('a case row', () => {
  it('names the verdict whatever the property, by the case\'s short name', () => {
    expect(caseRowOf(result('a', 'failed'))).toMatchObject({ name: 'a', status: 'failed', word: 'Failed', time: '2.9 s' })
    expect(caseRowOf(result('a', 'timeout'))).toMatchObject({ status: 'inconclusive', word: 'Inconclusive', message: 'timed out' })
    expect(caseRowOf(result('a', 'not_supported', { message: 'not supported: unbounded' }))).toMatchObject({ status: 'inconclusive', message: 'not supported: unbounded' })
    expect(caseRowOf(result('a', 'errored', { message: 'broke' }))).toMatchObject({ status: 'error', word: 'Error', message: 'broke' })
    expect(caseRowOf({ caseInfo: caseAt('a', 1), status: 'stale', message: 'Verification cancelled' })).toMatchObject({ status: 'not-run', word: 'Not run', message: 'cancelled', time: null })
  })

  it('says what an inconclusive and an errored case mean when the server sent no message', () => {
    expect(caseRowOf(result('a', 'inconclusive'))).toMatchObject({ status: 'inconclusive', message: CASE_MESSAGES.inconclusive })
    expect(caseRowOf(result('a', 'errored'))).toMatchObject({ status: 'error', message: CASE_MESSAGES.error })
  })

  it('shows the warnings of a case beside its verdict and its message', () => {
    const warnings = [{ description: 'a lamp is dark (root.lamp)', location: 'snippet.semantifyr:5', qualifiedName: null }]
    const warning = expect.stringContaining('snippet.semantifyr:5: a lamp is dark (root.lamp)')
    const passed = reportOf({ verdict: 'Passed', backendId: 'theta', seconds: 1, warnings })
    const errored = reportOf({ verdict: 'Errored', backendId: 'theta', seconds: 1, warnings })

    expect(caseRowOf(result('a', 'passed', { report: passed }))).toMatchObject({ status: 'passed', message: warning })
    const [message, warned] = caseRowOf(result('a', 'errored', { message: 'broke', report: errored })).message?.split('\n') ?? []
    expect(message).toBe('broke')
    expect(warned).toEqual(warning)
  })

  it('marks a result outdated and its validation, but not a case that waits', () => {
    expect(caseRowOf(result('a', 'passed', { outdated: true, witnessValidation: 'valid' }))).toMatchObject({ outdated: true, validation: 'validated' })
    expect(caseRowOf(result('a', 'passed', { validating: true, validationServerState: 'Running' }))).toMatchObject({ validation: 'validating' })
    expect(caseRowOf(result('a', 'passed', { witnessValidation: 'invalid' }))).toMatchObject({ validation: 'validation-failed' })
    expect(caseRowOf(result('a', 'running', { outdated: true }))).toMatchObject({ outdated: false, validation: null, time: null })
  })

  it('keeps the verdict of a case run again, with its trace and its count, until the new one arrives', () => {
    const rows = [
      result('a', 'failed', { status: 'running', serverState: 'Running', report: reportOf({ verdict: 'Failed', backendId: 'theta', seconds: 2.9, trace: sampleReport.trace }) }),
      result('b', 'passed', { status: 'queued' }),
      { caseInfo: caseAt('c', 1), status: 'queued' as const },
    ].map(caseRowOf)

    expect(rows[0]).toMatchObject({ status: 'failed', word: 'Failed', time: '2.9 s', hasTrace: true, waiting: true, rerun: 'running' })
    expect(rows[1]).toMatchObject({ status: 'passed', waiting: true, rerun: 'queued' })
    expect(rows[2]).toMatchObject({ status: 'queued', waiting: true, rerun: null })
    expect(countsOf(rows)).toEqual({ passed: 1, failed: 1, inconclusive: 0, error: 0, waiting: 1, total: 3 })
  })

  it('reads queued for a case sent to the server until the server reports it running, and running from then', () => {
    expect(caseRowOf({ caseInfo: caseAt('a', 1), status: 'running' })).toMatchObject({ status: 'queued', word: 'Queued', waiting: true })
    expect(caseRowOf({ caseInfo: caseAt('a', 1), status: 'running', serverState: 'Queued' })).toMatchObject({ status: 'queued', word: 'Queued' })
    expect(caseRowOf({ caseInfo: caseAt('a', 1), status: 'running', serverState: 'Running' })).toMatchObject({ status: 'running', word: 'Running' })
    expect(caseRowOf(result('a', 'failed', { status: 'running', serverState: 'Queued' }))).toMatchObject({ status: 'failed', rerun: 'queued' })
  })

  it('times a result by the server\'s metrics, else from when the server ran it', () => {
    expect(caseRowOf({ caseInfo: caseAt('a', 1), status: 'timeout', resultStatus: 'timeout', ranDuring: { start: 1_000, end: 61_400 } })).toMatchObject({ time: '60 s' })
    expect(caseRowOf(result('a', 'passed', { ranDuring: { start: 1_000, end: 61_400 } }))).toMatchObject({ time: '2.9 s' })
  })

  it('marks a validation validating only while the server runs it', () => {
    expect(caseRowOf(result('a', 'failed', { validating: true }))).toMatchObject({ validation: 'validation-queued' })
    expect(caseRowOf(result('a', 'failed', { validating: true, validationServerState: 'Queued' }))).toMatchObject({ validation: 'validation-queued' })
    expect(caseRowOf(result('a', 'failed', { validating: true, validationServerState: 'Running' }))).toMatchObject({ validation: 'validating' })
  })

  it('counts the verdicts and the waiting cases, and says the failed first', () => {
    const counts = countsOf([
      result('a', 'passed'),
      result('b', 'failed'),
      result('c', 'queued'),
      result('d', 'stale'),
    ].map(caseRowOf))
    expect(counts).toEqual({ passed: 1, failed: 1, inconclusive: 0, error: 0, waiting: 1, total: 4 })
    expect(countsPhrase(counts)).toBe('1 failed, 1 passed')
  })
})

describe('the status line', () => {
  it('reports a run with how many cases are done, closes it on the time the server ran its cases and its counts, and returns to rest', () => {
    const running: VerificationState = { phase: 'running', discovery: 'discovered', cases: [result('a', 'running'), result('b', 'passed')] }
    expect(shellStatus({ ...statusInput(), verification: running })).toMatchObject({ kind: 'busy', caseName: 'a', after: saying('1', '2') })

    const done: VerificationState = { phase: 'done', discovery: 'discovered', cases: [result('a', 'failed', { ranDuring: { start: 7_000, end: 8_000 } }), result('b', 'passed', { ranDuring: { start: 7_500, end: 9_200 } })] }
    const timing = { key: 'k', caseId: null, startedAt: 6_300, finishedAt: 10_000 }
    const closed = shellStatus({ ...statusInput(), verification: done, timing })
    expect(closed).toMatchObject({ kind: 'done', text: saying(countsPhrase(countsOf(done.cases.map(caseRowOf)))) })
    expect(secondsIn(closed.text)).toEqual(['2.2 s', '1.5 s'])
    expect(shellStatus({ ...statusInput(), verification: done, timing, now: 10_000 + CLOSING_LINE_MS })).toMatchObject({ kind: 'idle', text: saying('2') })
    const single = shellStatus({ ...statusInput(), verification: done, timing: { ...timing, caseId: 'example::b' } })
    expect(single).toMatchObject({ kind: 'done', text: saying(countsPhrase(countsOf([caseRowOf(done.cases[1]!)]))) })
    expect(secondsIn(single.text)).toEqual(['1.7 s', '2.0 s'])
  })

  it('times a run by the union of its cases\' running intervals, a gap where everything waited not counted, and not at all when nothing ran', () => {
    expect(runningTimeOf([{ start: 0, end: 3_000 }, { start: 1_000, end: 2_000 }, { start: 2_500, end: 4_000 }])).toBe(4_000)
    expect(runningTimeOf([{ start: 0, end: 1_000 }, { start: 5_000, end: 6_500 }])).toBe(2_500)
    expect(runningTimeOf([])).toBeNull()

    const neverRan: VerificationState = { phase: 'done', discovery: 'discovered', cases: [{ caseInfo: caseAt('a', 1), status: 'errored', resultStatus: 'errored' }] }
    const closed = shellStatus({ ...statusInput(), verification: neverRan, timing: { key: 'k', caseId: null, startedAt: 6_300, finishedAt: 10_000 } })
    expect(closed).toMatchObject({ kind: 'done', text: saying(countsPhrase(countsOf(neverRan.cases.map(caseRowOf)))) })
    expect(secondsIn(closed.text)).toEqual(['3.7 s'])
  })

  it('says how long a run waited with none of its cases running, the gaps included, and nothing under a second', () => {
    const timing = { key: 'k', caseId: null, startedAt: 0, finishedAt: 12_000 }
    const withGap: VerificationState = { phase: 'done', discovery: 'discovered', cases: [result('a', 'passed', { ranDuring: { start: 2_000, end: 5_000 } }), result('b', 'passed', { ranDuring: { start: 9_000, end: 12_000 } })] }
    expect(secondsIn(statusOf({ verification: withGap, timing, now: 12_000 }))).toEqual(['6.0 s', '6.0 s'])
    const withoutWait: VerificationState = { ...withGap, cases: [result('a', 'passed', { ranDuring: { start: 300, end: 7_000 } }), result('b', 'passed', { ranDuring: { start: 6_000, end: 12_000 } })] }
    expect(secondsIn(statusOf({ verification: withoutWait, timing, now: 12_000 }))).toEqual(['12 s'])
  })

  it('counts the cases cancelled in a run apart from the done ones, while it runs and when it closes', () => {
    const timing = { key: 'k', caseId: null, startedAt: 6_300, finishedAt: null }
    const withoutCancel: VerificationState = { phase: 'running', discovery: 'discovered', cases: [result('a', 'running', { serverState: 'Running' }), result('b', 'passed'), result('c', 'queued')] }
    const counted = shellStatus({ ...statusInput(), verification: withoutCancel, timing })
    expect(counted).toMatchObject({ caseName: 'a', after: saying('1', '3') })
    const cancelledC = { caseInfo: caseAt('c', 1), status: 'stale' as const, message: 'Verification cancelled', cancelledAt: 7_000 }
    const cancelledB = result('b', 'passed', { cancelledAt: 7_000 })
    const withCancel: VerificationState = { ...withoutCancel, cases: [result('a', 'running', { serverState: 'Running' }), cancelledB, cancelledC] }
    expect(shellStatus({ ...statusInput(), verification: withCancel, timing })).toMatchObject({ caseName: 'a', after: saying('0', '3', '2') })

    const closed: VerificationState = { phase: 'done', discovery: 'discovered', cases: [result('a', 'failed', { ranDuring: { start: 7_000, end: 9_000 } }), cancelledB, cancelledC] }
    const closing = shellStatus({ ...statusInput(), verification: closed, timing: { ...timing, finishedAt: 10_000 } })
    expect(closing).toMatchObject({ kind: 'done', text: saying(countsPhrase(countsOf([caseRowOf(closed.cases[0]!)])), '2') })
    expect(secondsIn(closing.text)).toEqual(['2.0 s', '1.7 s'])
  })

  it('names the case of a single run without a position', () => {
    const running: VerificationState = { phase: 'running', discovery: 'discovered', cases: [result('a', 'stale'), result('b', 'running')] }
    const timing = { key: 'k', caseId: 'example::b', startedAt: 6_300, finishedAt: null }
    expect(shellStatus({ ...statusInput(), verification: running, timing })).toMatchObject({ kind: 'busy', caseName: 'b', after: '' })
  })

  it('says the server is busy exactly when it queues a case of the session and runs none of them', () => {
    const queuedOnServer: VerificationState = { phase: 'running', discovery: 'discovered', cases: [result('a', 'running', { serverState: 'Queued' }), result('b', 'queued')] }
    const busy = shellStatus({ ...statusInput(), verification: queuedOnServer })
    expect(busy).toMatchObject({ kind: 'busy', caseName: 'a' })

    const validationRunning: VerificationState = { ...queuedOnServer, cases: [result('a', 'running', { serverState: 'Queued' }), result('b', 'failed', { validating: true, validationServerState: 'Running' })] }
    const verifying = shellStatus({ ...statusInput(), verification: validationRunning })
    expect(verifying).toMatchObject({ kind: 'busy', caseName: 'a' })
    expect(verifying.text).not.toBe(busy.text)

    const notReported: VerificationState = { ...queuedOnServer, cases: [result('a', 'running'), result('b', 'running')] }
    expect(shellStatus({ ...statusInput(), verification: notReported })).toMatchObject({ text: verifying.text, caseName: 'a', after: saying('0', '2') })

    const validationQueued: VerificationState = { phase: 'done', discovery: 'discovered', cases: [result('a', 'failed', { validating: true, validationServerState: 'Queued' })] }
    const validationWaits = shellStatus({ ...statusInput(), verification: validationQueued })
    expect(validationWaits).toMatchObject({ text: busy.text, caseName: 'a' })
    expect(validationWaits.after).not.toBe(busy.after)
  })

  it('names a case the server runs, not the first one sent, and how many more it runs', () => {
    const verification: VerificationState = { phase: 'running', discovery: 'discovered', cases: [result('a', 'running', { serverState: 'Queued' }), result('b', 'running', { serverState: 'Running' }), result('c', 'running', { serverState: 'Running' })] }
    expect(shellStatus({ ...statusInput(), verification })).toMatchObject({ caseName: 'b', after: saying('1', '0', '3') })
  })

  it('says the results are outdated before it says the model is unsaved', () => {
    const outdated: VerificationState = { phase: 'done', discovery: 'discovered', cases: [result('a', 'failed', { outdated: true }), result('b', 'passed', { outdated: true })] }
    const changed = shellStatus({ ...statusInput(), verification: outdated, unsaved: true })
    expect(changed).toMatchObject({ kind: 'idle', text: saying('2') })
    expect(changed.unsaved).toBeUndefined()
    const fresh: VerificationState = { phase: 'done', discovery: 'discovered', cases: [result('a', 'failed')] }
    expect(shellStatus({ ...statusInput(), verification: fresh, unsaved: true })).toMatchObject({ kind: 'idle', unsaved: true })
  })

  it('says why Verify all did not run, and what initializes', () => {
    expect(shellStatus({ ...statusInput(), blockedErrors: 2 })).toMatchObject({ kind: 'problem', text: saying('2') })
    expect(shellStatus({ ...statusInput(), blockedErrors: 1 })).toMatchObject({ kind: 'problem', text: saying('1') })
    const initializing = startStep(STEPS, InitializationSteps.connect.id, 0)
    expect(shellStatus({ ...statusInput(), initialization: initializing })).toMatchObject({ kind: 'busy', text: saying(statusInput().languageName, InitializationSteps.connect.label) })
  })

  it('says the language server initializes once the cases are known, and what a queued verification waits for', () => {
    const verification: VerificationState = { phase: 'idle', discovery: 'discovered', cases: [result('a', 'stale')] }
    const initializing = shellStatus({ ...statusInput(), initialization: CASES_KNOWN, verification })
    expect(initializing).toMatchObject({ kind: 'busy', text: saying(InitializationSteps.initialize.label) })
    const queuedAll = shellStatus({ ...statusInput(), initialization: CASES_KNOWN, verification, queued: { caseId: null } })
    expect(queuedAll).toMatchObject({ kind: 'busy', text: saying(InitializationSteps.initialize.label) })
    expect(queuedAll.text).not.toBe(initializing.text)
    expect(shellStatus({ ...statusInput(), initialization: FINDING_CASES, queued: { caseId: null } })).toMatchObject({ kind: 'busy', text: saying(InitializationSteps.cases.label) })
    expect(shellStatus({ ...statusInput(), initialization: CASES_KNOWN, verification, queued: { caseId: 'example::a' } })).toMatchObject({ kind: 'busy', caseName: 'a', after: saying(InitializationSteps.initialize.label) })
  })

  it('times a step that started after the view\'s clock last ticked from zero, never below', () => {
    const step = startStep(STEPS, InitializationSteps.initialize.id, 10_400).steps[1]!

    expect(stepTimeText(step, 10_000, 'failed')).toBe('0 s')
    expect(stepTimeText(step, 12_500, 'failed')).toBe('2 s')
  })

  it('says when the next attempt to connect comes, for a refusal and for a lost connection', () => {
    const refused = connectionLost(INITIAL_CONNECTION, 'connecting', 'Session limit reached', { reconnecting: true, refused: true, retryAt: 26_000 })
    expect(shellStatus({ ...statusInput(), connection: refused })).toEqual({ kind: 'warning', text: expect.stringContaining('16 s') })
    const lost = connectionLost(INITIAL_CONNECTION, 'connecting', 'Connection lost', { reconnecting: true, retryAt: 13_400 })
    expect(shellStatus({ ...statusInput(), connection: lost })).toMatchObject({ kind: 'warning', text: expect.stringContaining('4 s'), action: 'reconnect' })
    expect(statusOf({ connection: lost, now: 14_000 })).not.toMatch(/\d s/)
  })

  it('offers what fixes session trouble', () => {
    expect(shellStatus({ ...statusInput(), connection: connectionLost(INITIAL_CONNECTION, 'failed', 'Session terminated', { terminated: true }) })).toMatchObject({ kind: 'warning', action: 'reconnect' })
    expect(shellStatus({ ...statusInput(), connection: connectionLost(INITIAL_CONNECTION, 'disconnected', null) })).toMatchObject({ kind: 'idle', action: 'connect' })
    expect(shellStatus({ ...statusInput(), catalog: 'waiting' })).toEqual({ kind: 'warning', text: expect.any(String) })
  })
})

describe('the connection indicator', () => {
  it('tells a refusal, a termination and a load apart', () => {
    const refused = connectionLost(INITIAL_CONNECTION, 'connecting', 'Session limit reached', { reconnecting: true, refused: true, retryAt: 16_000 })
    expect(connectionView('ready', refused, true, 'live.example', 'SysML v2')).toMatchObject({ look: 'failure', reason: 'refused, retrying', action: 'reconnect' })
    const terminated = connectionLost(INITIAL_CONNECTION, 'failed', 'Session terminated', { terminated: true })
    expect(connectionView('ready', terminated, true, 'live.example', 'SysML v2')).toMatchObject({ reason: 'terminated', action: 'restart', actionLabel: 'Reconnect' })
    expect(connectionView('ready', connectionConnected(INITIAL_CONNECTION, 0), false, 'live.example', 'SysML v2').look).toBe('busy')
    expect(connectionView('waiting', INITIAL_CONNECTION, false, 'live.example', 'SysML v2')).toMatchObject({ reason: 'retrying', action: null })
  })
})

describe('the portfolios', () => {
  it('offers the combined portfolios with the names and descriptions of the server, then the single-backend portfolios the server has', () => {
    const choices = portfolioChoices([
      { id: 'smart', displayName: 'Smart', description: 'Runs the installed backends side by side.', unavailable: null, combined: true, backends: [], legs: [] },
      { id: 'all-agree', displayName: 'All agree', description: '', unavailable: null, combined: true, backends: [], legs: [] },
      { id: 'theta', displayName: 'Theta', description: '', unavailable: null, combined: false, backends: [], legs: [] },
      { id: 'nuxmv-ic3-invar', displayName: 'nuXmv', description: '', unavailable: { reason: 'nuXmv is not on PATH', hints: [] }, combined: false, backends: [], legs: [] },
    ])
    expect(choices.combined).toEqual([
      { id: 'smart', name: 'Smart', detail: 'Runs the installed backends side by side.' },
      { id: 'all-agree', name: 'All agree', detail: null },
    ])
    expect(choices.singleBackend.map((choice) => {
      return choice.name
    })).toEqual(['Theta'])
  })
})

describe('the read-only tabs', () => {
  it('opens a document once, shows it and updates its text, and returns to the model when it closes', () => {
    const tabs = createDocumentTabs()
    const document = { id: 'oxsts', label: 'a.semantifyr', uri: 'live-derived:/oxsts/a.semantifyr', languageId: 'oxsts', text: 'one' }
    tabs.open(document)
    tabs.open(document, { start: { line: 1, character: 0 }, end: { line: 1, character: 2 } })
    expect(tabs.state.get()).toMatchObject({ active: 'oxsts', selection: { id: 'oxsts', sequence: 1 } })
    expect(tabs.state.get().tabs).toHaveLength(1)
    tabs.update('oxsts', 'two')
    expect(tabs.state.get().tabs[0]?.text).toBe('two')
    tabs.close('oxsts')
    expect(tabs.state.get()).toMatchObject({ tabs: [], active: null })
  })

  it('names a library file under a scheme of its own, whichever address the language gives it', () => {
    const builtin = 'file:///workspace/.semantifyr/builtin/standard.semantifyr'
    expect(isLibraryFileUri(builtin, [builtin])).toBe(true)
    expect(isLibraryFileUri('file:///workspace/snippet.semantifyr', [builtin])).toBe(false)
    expect(serverUriOfLibrary(libraryUriOf(builtin))).toBe(builtin)
    const worker = `${window.location.origin}/sysml-worker/library/Kernel%20Libraries/ScalarValues.kerml`
    expect(libraryUriOf(worker)).toBe('live-library:/sysml-library/Kernel%20Libraries/ScalarValues.kerml')
    expect(libraryTabOf(libraryUriOf(worker), 'plaintext')).toMatchObject({ label: 'ScalarValues.kerml', languageId: 'sysml' })
  })
})

describe('the editor colours', () => {
  it('take every colour from the tokens, rgba as hex with alpha', () => {
    expect(toHexColor('rgba(60, 50, 30, 0.035)')).toBe('#3c321e09')
    expect(toHexColor(' #fbfaf6')).toBe('#fbfaf6')
    const colors = editorColorsFrom((name) => {
      return name === '--surface-editor' ? '#fbfaf6' : '#000000'
    })
    expect(colors.workbench['editor.background']).toBe('#fbfaf6')
    expect(colors.semanticRules.class).toBe('#000000')
  })
})

describe('the stores', () => {
  it('tell their owner while anyone listens', () => {
    const demands: boolean[] = []
    const store = createDemandStore(0, (demanded) => {
      demands.push(demanded)
    })
    const first = store.subscribe(() => {})
    const second = store.subscribe(() => {})
    first()
    first()
    second()
    expect(demands).toEqual([true, false])
  })
})
