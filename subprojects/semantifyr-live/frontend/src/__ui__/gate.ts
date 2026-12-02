/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type { VerificationCaseResult } from '@semantifyr/editor-common'

import type { CaseRequest } from './fake/session'

export interface Gate {
  passed: Promise<void>
  open: () => void
}

export function gate(): Gate {
  let open = (): void => {}
  const passed = new Promise<void>((resolve) => {
    open = resolve
  })
  return { passed, open }
}

// the requests of the cases, each waiting for its case's gate or ending as the client cancels it
export class Held {
  private readonly gates = new Map<string, Gate>()
  readonly started: string[] = []

  gateOf(name: string): Gate {
    let caseGate = this.gates.get(name)
    if (!caseGate) {
      caseGate = gate()
      this.gates.set(name, caseGate)
    }
    return caseGate
  }

  open(...names: string[]): void {
    for (const name of names) {
      this.gateOf(name).open()
    }
  }

  readonly wait = async (request: CaseRequest): Promise<void> => {
    const name = request.caseId?.split('::').at(-1) ?? ''
    this.started.push(name)
    await Promise.race([
      this.gateOf(name).passed,
      new Promise<void>((resolve) => {
        request.signal.addEventListener('abort', () => {
          resolve()
        })
      }),
    ])
  }

  readonly verify = async (request: CaseRequest, stated: () => VerificationCaseResult): Promise<VerificationCaseResult> => {
    await this.wait(request)
    return stated()
  }
}
