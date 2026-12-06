/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { afterEach, describe, expect, it, vi } from 'vitest'
import type { VerificationCaseSpecification } from '@semantifyr/editor-common'
import { InitializationSteps, isInitialized, type InitializationState } from '../../lib/stores/initialization'
import type { LspClient } from '../../lib/verification/runs'
import { clientOf } from '../helpers/client'
import { createTestLive, type TestLive } from '../helpers/live'
import { servedFlavors } from '../fixtures/flavors'

// Goal: a session's initialization always ends with the cases listed or with the reason they are not, whatever the session answers to the discovery

vi.mock('vscode', () => {
  return {}
})

vi.mock('../../lib/session/monaco', () => {
  return {}
})

const CASES: VerificationCaseSpecification[] = [
  {
    id: 'a',
    label: 'Case a',
    location: {
      uri: 'file:///workspace/snippet.semantifyr',
      range: { start: { line: 1, character: 0 }, end: { line: 1, character: 1 } },
    },
  },
]

// answers a discovery as `answer` says, counting the discoveries asked
function discoveryClient(answer: (attempt: number) => Promise<unknown>): { client: LspClient, attempts: () => number } {
  let attempts = 0
  return {
    client: clientOf({
      sendRequest: async (method) => {
        if (method !== 'workspace/executeCommand') {
          return null
        }
        attempts += 1
        return answer(attempts)
      },
      sendNotification: () => {},
    }),
    attempts: () => {
      return attempts
    },
  }
}

function casesStep(state: InitializationState): InitializationState['steps'][number] | undefined {
  return state.steps.find((step) => {
    return step.id === InitializationSteps.cases.id
  })
}

async function openConnected(client: LspClient, retries: readonly number[], timeoutMs = 1000, initializing = false): Promise<TestLive> {
  const test = createTestLive(client, servedFlavors, { discoveryRetryMs: retries, discoveryTimeoutMs: timeoutMs, initializing })
  test.live.start('/language')
  await vi.waitFor(() => {
    expect(test.live.workspace.get().runtime).not.toBeNull()
  })
  const record = test.live.documents.get().get(test.live.workspace.get().documentKey!)!
  test.models.open(record.uri, record.text)
  test.runtime().connect()
  return test
}

describe('finding the verification cases', () => {
  let open: TestLive | null = null

  afterEach(async () => {
    await open?.live.dispose()
    open = null
  })

  it('asks again a session that did not have the document yet, and lists the cases', async () => {
    const session = discoveryClient(async (attempt) => {
      if (attempt === 1) {
        throw new Error('No resource registered for uri=file:///workspace/snippet.semantifyr')
      }
      return CASES
    })
    open = await openConnected(session.client, [10])

    await vi.waitFor(() => {
      expect(isInitialized(open!.live.initialization.get())).toBe(true)
    })
    expect(session.attempts()).toBeGreaterThanOrEqual(2)
    expect(open.live.verification.get().get(open.live.workspace.get().documentKey!)?.cases).toHaveLength(1)
  })

  it('ends initialization with the reason once a session keeps refusing', async () => {
    const session = discoveryClient(async () => {
      throw new Error('No resource registered for uri=file:///workspace/snippet.semantifyr')
    })
    open = await openConnected(session.client, [10, 10])

    await vi.waitFor(() => {
      expect(casesStep(open!.live.initialization.get())?.state).toBe('failed')
    })
    expect(session.attempts()).toBeGreaterThanOrEqual(3)
    expect(casesStep(open.live.initialization.get())?.reason).toBe('The verification cases could not be listed. No resource registered for uri=file:///workspace/snippet.semantifyr')
  })

  it('ends initialization with what it waited for when a session never answers', async () => {
    const session = discoveryClient(() => {
      return new Promise(() => {})
    })
    open = await openConnected(session.client, [], 50)

    await vi.waitFor(() => {
      expect(casesStep(open!.live.initialization.get())?.state).toBe('failed')
    })
    expect(casesStep(open.live.initialization.get())?.reason).toBe('The verification cases could not be listed. The server did not list the verification cases within 0 s.')
  })

  it('lists the cases after a failure once the model changes', async () => {
    let refusing = true
    const session = discoveryClient(async () => {
      if (refusing) {
        throw new Error('refused')
      }
      return CASES
    })
    open = await openConnected(session.client, [])
    await vi.waitFor(() => {
      expect(casesStep(open!.live.initialization.get())?.state).toBe('failed')
    })

    refusing = false
    open.models.edit('file:///workspace/snippet.semantifyr', 'edited model')

    await vi.waitFor(() => {
      expect(isInitialized(open!.live.initialization.get())).toBe(true)
    })
  })

  it('asks for the cases again once the language server has initialized, though the discovery at the connect found nothing to ask', async () => {
    let documentKnown = false
    const session = discoveryClient(async () => {
      if (!documentKnown) {
        throw new Error('No resource registered for uri=file:///workspace/snippet.semantifyr')
      }
      return CASES
    })
    open = await openConnected(session.client, [60_000], 1000, true)
    await vi.waitFor(() => {
      expect(open!.live.verification.get().get(open!.live.workspace.get().documentKey!)?.discovery).toBe('idle')
    })
    const asked = session.attempts()

    documentKnown = true
    open.runtime().initialized()

    await vi.waitFor(() => {
      expect(isInitialized(open!.live.initialization.get())).toBe(true)
    })
    expect(session.attempts()).toBe(asked + 1)
  })

  it('ends the initialization of the language server with what it waited for when the model\'s diagnostics never come, and leaves a queued verification to the server', async () => {
    const commands: string[] = []
    const client = clientOf({
      sendRequest: async (method, parameters) => {
        if (method !== 'workspace/executeCommand') {
          return null
        }
        const { command } = parameters as { command: string }
        commands.push(command)
        return command === 'oxsts.case.discover' ? CASES : new Promise(() => {})
      },
      sendNotification: () => {},
    })
    open = createTestLive(client, servedFlavors, { initializing: true, initializationTimeoutMs: 400 })
    open.live.start('/language')
    await vi.waitFor(() => {
      expect(open!.live.workspace.get().runtime).not.toBeNull()
    })
    const record = open.live.documents.get().get(open.live.workspace.get().documentKey!)!
    open.models.open(record.uri, record.text)
    open.runtime().connect()
    await vi.waitFor(() => {
      expect(casesStep(open!.live.initialization.get())?.state).toBe('done')
    })
    open.live.verifyCase('a')
    expect(commands).not.toContain('oxsts.case.verify')

    await vi.waitFor(() => {
      expect(open!.live.initialization.get().steps.find((step) => {
        return step.id === InitializationSteps.initialize.id
      })?.reason).toBe('Initializing the language server did not end within 0 s.')
    })
    await vi.waitFor(() => {
      expect(commands).toContain('oxsts.case.verify')
    })
    expect(open.live.queuedVerification.get()).toBeNull()
  })
})
