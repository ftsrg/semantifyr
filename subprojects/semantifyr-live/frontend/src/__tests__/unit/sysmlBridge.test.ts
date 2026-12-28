/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { describe, expect, it } from 'vitest'
import { caseOutcomeOf, VerificationStatus, type VerificationCaseResult, type VerificationReport } from '@semantifyr/editor-common'
import { createSysmlBridge, mapperProblems, SYSML_OXSTS_URI } from '../../lib/session/sysmlBridge'
import { clientOf, type FakeClient } from '../helpers/client'

const fileUri = 'file:///workspace/snippet.sysml'
const sysmlRange = { start: { line: 4, character: 0 }, end: { line: 9, character: 1 } }
const oxstsRange = { start: { line: 40, character: 0 }, end: { line: 60, character: 1 } }
const report = { verificationCase: 'semantifyr::sysml::model::LampNeverLit', portfolioId: 'smart', result: { verdict: 'Failed', message: null }, warnings: [], trace: { steps: [] } } as unknown as VerificationReport
const nameMap = { modelHash: 'abc' }
const sysmlElements: Record<string, { path: string; document?: string }> = {
  'semantifyr::sysml::model::Lamp::behavior': { path: 'Lamp::behavior' },
  'semantifyr::sysml::parts::Switch::state': { path: 'Switch::state', document: 'parts/switch.sysml' },
}
const witnessUri = 'file:///workspace/.artifacts/case/witness.semantifyr'

interface Command {
  command: string
  arguments: unknown[]
}

function failedResult(): VerificationCaseResult {
  return {
    status: null,
    message: null,
    portfolioId: null,
    report,
    witnessUri,
    traceUri: null,
    errors: null,
  }
}

function stubWorker(oxsts: string | null = 'mapped'): FakeClient & { requests: Command[] } {
  const requests: Command[] = []
  return {
    requests,
    sendNotification: () => {},
    sendRequest: (_method, params) => {
      const request = params as Command
      requests.push(request)
      switch (request.command) {
        case 'syside.semantifyr.sysml.oxsts':
          return Promise.resolve({ oxsts: oxsts ?? undefined, nameMap, diagnostics: [] })
        case 'syside.semantifyr.sysml.verificationCases':
          return Promise.resolve([{ name: 'LampNeverLit', range: sysmlRange }])
        case 'syside.semantifyr.sysml.trace':
          return Promise.resolve('part def LampNeverLitTrace;')
        case 'syside.semantifyr.sysml.elements':
          return Promise.resolve((request.arguments[0] as { names: string[] }).names.map((name) => {
            return sysmlElements[name] ?? null
          }))
        default:
          return Promise.reject(new Error(`unexpected ${request.command}`))
      }
    },
  }
}

function stubOxsts(result = failedResult()) {
  const commands: Command[] = []
  const notifications: { method: string; params: unknown }[] = []
  const client: FakeClient = {
    sendNotification: (method, params) => {
      notifications.push({ method, params })
    },
    sendRequest: (_method, params) => {
      const request = params as Command
      commands.push(request)
      switch (request.command) {
        case 'oxsts.case.discover':
          return Promise.resolve([
            {
              id: 'semantifyr::sysml::model::LampNeverLit',
              label: 'LampNeverLit',
              location: { uri: SYSML_OXSTS_URI, range: oxstsRange },
            },
          ])
        case 'oxsts.case.verify':
          return Promise.resolve(result)
        case 'oxsts.case.validateWitness':
          return Promise.resolve({ status: 'valid', message: null, portfolioId: null, report: null })
        default:
          return Promise.reject(new Error(`unexpected ${request.command}`))
      }
    },
  }
  return { client, commands, notifications }
}

function verifyRequest(worker: FakeClient, oxsts: FakeClient) {
  const bridge = createSysmlBridge({ fileUri, getWorkerClient: () => {
    return clientOf(worker)
  }, getOxstsClient: () => {
    return clientOf(oxsts)
  } })
  const verifyArguments = { uri: fileUri, range: sysmlRange, portfolio: 'smart' }
  return {
    bridge,
    run: () => {
      return bridge.client.sendRequest<VerificationCaseResult>('workspace/executeCommand', { command: 'sysml.case.verify', arguments: [verifyArguments] })
    },
  }
}

describe('sysml bridge', () => {
  it('discovers the verification case elements in the edited document', async () => {
    const bridge = createSysmlBridge({ fileUri, getWorkerClient: () => {
      return clientOf(stubWorker())
    }, getOxstsClient: () => {
      return undefined
    } })

    await expect(bridge.client.sendRequest('workspace/executeCommand', { command: 'sysml.case.discover', arguments: [fileUri] })).resolves.toEqual([
      { id: 'LampNeverLit', label: 'LampNeverLit', location: { uri: fileUri, range: sysmlRange } },
    ])
  })

  it('verifies the mapped case through the OXSTS session and lifts the trace', async () => {
    const worker = stubWorker()
    const oxsts = stubOxsts()
    const { run, bridge } = verifyRequest(worker, oxsts.client)

    const result = await run()

    expect(oxsts.notifications).toEqual([
      {
        method: 'textDocument/didOpen',
        params: { textDocument: { uri: SYSML_OXSTS_URI, languageId: 'oxsts', version: 1, text: 'mapped' } },
      },
    ])
    expect(oxsts.commands[1]).toEqual({
      command: 'oxsts.case.verify',
      arguments: [{ uri: SYSML_OXSTS_URI, range: oxstsRange, portfolio: 'smart' }],
    })
    expect(worker.requests.at(-1)).toEqual({
      command: 'syside.semantifyr.sysml.trace',
      arguments: [{ uri: fileUri, report, nameMap }],
    })
    expect(result.witnessUri).toBe(witnessUri)
    const traceUri = result.traceUri ?? ''
    expect(traceUri).toBe('file:///workspace/traces/LampNeverLit.trace.sysml')
    await expect(bridge.client.sendRequest('semantifyr/live/session/document/read', { uri: traceUri })).resolves.toEqual({ text: 'part def LampNeverLitTrace;' })
  })

  it('shows each error on its SysML element, or at its OXSTS location without one', async () => {
    const libraryError: VerificationCaseResult = {
      status: VerificationStatus.Errored,
      message: 'snippet.semantifyr:12: exhibits two states\nsnippet.semantifyr:16: is stuck\nsnippet.semantifyr:20: has no initial state\nsnippet.semantifyr:24: is unnamed',
      portfolioId: 'smart',
      report: null,
      witnessUri: null,
      traceUri: null,
      errors: [
        { description: 'exhibits two states', location: 'snippet.semantifyr:12', qualifiedName: 'semantifyr::sysml::model::Lamp::behavior' },
        { description: 'is stuck', location: 'snippet.semantifyr:16', qualifiedName: 'semantifyr::sysml::parts::Switch::state' },
        { description: 'has no initial state', location: 'snippet.semantifyr:20', qualifiedName: 'semantifyr::sysml::model::Lamp::spare' },
        { description: 'is unnamed', location: 'snippet.semantifyr:24', qualifiedName: null },
      ],
    }
    const worker = stubWorker()
    const { run } = verifyRequest(worker, stubOxsts(libraryError).client)

    const result = await run()

    expect(worker.requests.at(-1)?.arguments).toEqual([
      {
        nameMap,
        names: [
          'semantifyr::sysml::model::Lamp::behavior',
          'semantifyr::sysml::parts::Switch::state',
          'semantifyr::sysml::model::Lamp::spare',
        ],
      },
    ])
    expect(result.message).toBe('snippet.sysml: Lamp::behavior: exhibits two states\nparts/switch.sysml: Switch::state: is stuck\nsnippet.semantifyr:20: has no initial state\nsnippet.semantifyr:24: is unnamed')
  })

  it('shows each warning of the library on its SysML element and keeps the verdict', async () => {
    const warned: VerificationCaseResult = {
      ...failedResult(),
      report: {
        ...report,
        warnings: [
          { description: 'is idle', location: 'snippet.semantifyr:12', qualifiedName: 'semantifyr::sysml::model::Lamp::behavior' },
          { description: 'is spare', location: 'snippet.semantifyr:20', qualifiedName: 'semantifyr::sysml::model::Lamp::spare' },
        ],
      },
    }
    const { run } = verifyRequest(stubWorker(), stubOxsts(warned).client)

    const result = await run()

    expect(result.report?.result.verdict).toBe('Failed')
    expect(result.report?.warnings.map((warning) => {
      return `${warning.location}: ${warning.description}`
    })).toEqual([
      'snippet.sysml: Lamp::behavior: is idle',
      'snippet.semantifyr:20: is spare',
    ])
  })

  it('keeps the verdict and the place of a warning whose SysML element cannot be looked up', async () => {
    const warnings = [{ description: 'is idle', location: 'snippet.semantifyr:12', qualifiedName: 'semantifyr::sysml::model::Lamp::behavior' }]
    const worker = stubWorker()
    const stubbed = worker.sendRequest
    worker.sendRequest = (method, params) => {
      return (params as Command).command === 'syside.semantifyr.sysml.elements'
        ? Promise.reject(new Error('the name map cannot be read'))
        : stubbed(method, params)
    }
    const { run } = verifyRequest(worker, stubOxsts({ ...failedResult(), report: { ...report, warnings } }).client)

    const result = await run()

    expect(result.report?.result.verdict).toBe('Failed')
    expect(result.report?.warnings).toEqual(warnings)
  })

  it('sends the name map of the mapping that was verified, not the current one', async () => {
    const worker = stubWorker()
    const stubbed = worker.sendRequest
    let hashes = 0
    worker.sendRequest = (method, params) => {
      return (params as Command).command === 'syside.semantifyr.sysml.oxsts'
        ? Promise.resolve({ oxsts: 'mapped', nameMap: { modelHash: `hash${++hashes}` }, diagnostics: [] })
        : stubbed(method, params)
    }
    const oxsts = stubOxsts()
    const bridge = createSysmlBridge({ fileUri, getWorkerClient: () => {
      return clientOf(worker)
    }, getOxstsClient: () => {
      return clientOf(oxsts.client)
    } })
    const verifying = oxsts.client.sendRequest
    oxsts.client.sendRequest = async (method, params) => {
      if ((params as Command).command === 'oxsts.case.verify') {
        await bridge.readMapping()
      }
      return verifying(method, params)
    }

    await bridge.client.sendRequest('workspace/executeCommand', {
      command: 'sysml.case.verify',
      arguments: [{ uri: fileUri, range: sysmlRange }],
    })

    expect(worker.requests.at(-1)?.arguments).toEqual([
      { uri: fileUri, report, nameMap: { modelHash: 'hash1' } },
    ])
  })

  it('sends a full-text change for a changed mapping and reopens on a new session', async () => {
    let oxstsText = 'first'
    const worker = stubWorker()
    const stubbed = worker.sendRequest
    worker.sendRequest = (method, params) => {
      const request = params as Command
      return request.command === 'syside.semantifyr.sysml.oxsts' ? Promise.resolve({ oxsts: oxstsText, diagnostics: [] }) : stubbed(method, params)
    }
    let session = stubOxsts()
    const firstSession = session
    const bridge = createSysmlBridge({ fileUri, getWorkerClient: () => {
      return clientOf(worker)
    }, getOxstsClient: () => {
      return clientOf(session.client)
    } })
    const verify = () => {
      return bridge.client.sendRequest('workspace/executeCommand', { command: 'sysml.case.verify', arguments: [{ uri: fileUri, range: sysmlRange }] })
    }

    await verify()
    oxstsText = 'second'
    await verify()
    session = stubOxsts()
    await verify()

    expect(firstSession.notifications.map((notification) => {
      return notification.method
    })).toEqual([
      'textDocument/didOpen',
      'textDocument/didChange',
    ])
    expect(firstSession.notifications[1]?.params).toEqual({
      textDocument: { uri: SYSML_OXSTS_URI, version: 2 },
      contentChanges: [{ text: 'second' }],
    })
    expect(session.notifications.map((notification) => {
      return notification.method
    })).toEqual(['textDocument/didOpen'])
  })

  it('errors without reaching the backend when no case is at the requested range', async () => {
    const oxsts = stubOxsts()
    const bridge = createSysmlBridge({ fileUri, getWorkerClient: () => {
      return clientOf(stubWorker())
    }, getOxstsClient: () => {
      return clientOf(oxsts.client)
    } })
    const otherRange = { start: { line: 12, character: 0 }, end: { line: 14, character: 1 } }

    const result = await bridge.client.sendRequest<VerificationCaseResult>('workspace/executeCommand', { command: 'sysml.case.verify', arguments: [{ uri: fileUri, range: otherRange }] })

    expect(result.status).toBe(VerificationStatus.Errored)
    expect(oxsts.commands).toEqual([])
  })

  it('does not reach the backend when the model has no OXSTS', async () => {
    const worker = stubWorker(null)
    const oxsts = stubOxsts()
    const { run } = verifyRequest(worker, oxsts.client)

    const result = await run()

    expect(result.status).toBe(VerificationStatus.Errored)
    expect(oxsts.commands).toEqual([])
    expect(oxsts.notifications).toEqual([])
  })

  it('keeps the verdict and says so when the trace cannot be lifted', async () => {
    const worker = stubWorker()
    const stubbed = worker.sendRequest
    worker.sendRequest = (method, params) => {
      return (params as Command).command === 'syside.semantifyr.sysml.trace' ? Promise.reject(new Error('no such element')) : stubbed(method, params)
    }
    const { run, bridge } = verifyRequest(worker, stubOxsts().client)

    const result = await run()

    expect(caseOutcomeOf(result).status).toBe(VerificationStatus.Failed)
    expect(caseOutcomeOf(result).message).toContain('no such element')
    await expect(bridge.client.sendRequest('semantifyr/live/session/document/read', { uri: result.traceUri })).resolves.toEqual({ text: null })
  })

  it('validates the OXSTS witness through the OXSTS session', async () => {
    const oxsts = stubOxsts()
    const { run, bridge } = verifyRequest(stubWorker(), oxsts.client)
    const result = await run()

    await bridge.client.sendRequest('workspace/executeCommand', {
      command: 'sysml.witness.validate',
      arguments: [{ uri: result.witnessUri, range: oxstsRange }],
    })

    expect(oxsts.commands.at(-1)).toEqual({
      command: 'oxsts.case.validateWitness',
      arguments: [{ uri: witnessUri, range: oxstsRange }],
    })
  })

  it('reports a running OXSTS case at its SysML location', async () => {
    const { run, bridge } = verifyRequest(stubWorker(), stubOxsts().client)
    await run()
    const params = { active: [{ verificationId: '1', location: { uri: SYSML_OXSTS_URI, range: oxstsRange } }] }

    expect(bridge.translateNotification('semantifyr/live/session/verification/changed', params)).toEqual({
      active: [{ verificationId: '1', location: { uri: fileUri, range: sysmlRange } }],
    })
  })

  it('renders only the mapper diagnostics, keeping their severity', () => {
    const range = { start: { line: 1, character: 2 }, end: { line: 1, character: 8 } }

    expect(mapperProblems({
      diagnostics: [
        { range, message: 'unsupported', severity: 2, source: 'semantifyr', code: 'unsupported-construct' },
        { range, message: 'parse error', severity: 1, source: 'sysml' },
      ],
    })).toEqual([
      { severity: 'warning', startLine: 1, startColumn: 2, endLine: 1, endColumn: 8, message: 'unsupported', source: 'semantifyr', code: 'unsupported-construct' },
    ])
  })
})
