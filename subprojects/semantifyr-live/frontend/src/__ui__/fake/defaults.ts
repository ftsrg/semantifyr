/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type {
  BackendInfo,
  PortfoliosResponse,
  ReportTrace,
  VerificationCaseResult,
  VerificationReport,
  WitnessValidationResult,
} from '@semantifyr/editor-common'

import type { FlavorInfo, FlavorsResponse, InfoResponse } from '../../lib/api/types'
import { reportOf, type ReportSeed } from '../../__tests__/fixtures/reports'

export const INFO: InfoResponse = {
  uptime: 'PT10M',
  version: '0.1.0',
  commit: '0123456789',
  activeSessions: 0,
  maxSessions: 256,
}

function oxstsFlavor(id: string, displayName: string, description: string, library: string | null, libraryName: string | null): FlavorInfo {
  return {
    id,
    displayName,
    description,
    languageId: 'oxsts',
    library,
    libraryName,
    fileName: 'snippet.semantifyr',
    verificationCommand: 'oxsts.case.verify',
    discoveryCommand: 'oxsts.case.discover',
    validateWitnessCommand: 'oxsts.case.validateWitness',
    validateWitnessByCase: false,
    compiledOxstsCommand: null,
  }
}

export const FLAVORS: FlavorsResponse = {
  flavors: [
    oxstsFlavor('oxsts', 'Semantifyr', 'Semantifyr\'s language for semantics', null, null),
    oxstsFlavor('oxsts-with-gamma-library', 'Semantifyr with the Gamma library', 'Gamma\'s semantics', 'gamma', 'Gamma'),
    oxstsFlavor('oxsts-with-sysml-library', 'Semantifyr with the SysML v2 library', 'SysML v2\'s semantics', 'sysml', 'SysML v2'),
    {
      id: 'gamma',
      displayName: 'Gamma',
      description: 'The Gamma Statechart Composition Framework',
      languageId: 'gamma',
      library: 'gamma',
      libraryName: null,
      fileName: 'snippet.gamma',
      verificationCommand: 'gamma.case.verify',
      discoveryCommand: 'gamma.case.discover',
      validateWitnessCommand: 'gamma.witness.validate',
      validateWitnessByCase: true,
      compiledOxstsCommand: 'gamma.compiled.oxsts',
    },
  ],
}

const THETA: BackendInfo = { id: 'theta', displayName: 'Theta' }

const SPIN: BackendInfo = { id: 'spin', displayName: 'Spin' }

export const PORTFOLIOS: PortfoliosResponse = {
  portfolios: [
    {
      id: 'smart',
      displayName: 'Smart',
      description: 'Runs the installed backends in stages and takes the first trusted answer.',
      unavailable: null,
      combined: true,
      backends: [
        THETA,
        SPIN,
      ],
      legs: [],
    },
    {
      id: 'all-agree',
      displayName: 'All agree',
      description: 'Runs every installed backend and requires their trusted answers to agree.',
      unavailable: null,
      combined: true,
      backends: [
        THETA,
        SPIN,
      ],
      legs: [],
    },
    {
      id: 'theta',
      displayName: 'Theta',
      description: 'Runs Theta\'s configurations side by side and takes the first answer.',
      unavailable: null,
      combined: false,
      backends: [
        THETA,
      ],
      legs: [],
    },
    {
      id: 'spin-safe-dfs',
      displayName: 'Spin safe-dfs',
      description: 'Runs the safe-dfs configuration of spin alone.',
      unavailable: null,
      combined: false,
      backends: [
        SPIN,
      ],
      legs: [],
    },
  ],
  defaultPortfolio: 'smart',
}

export const BUILTIN_LIBRARY_URI = 'file:///workspace/.semantifyr/builtin/standard.semantifyr'

export const BUILTIN_LIBRARY = `package semantifyr

extern datatype bool

extern datatype int

extern datatype string

annotation Trace

annotation VerificationCase
`

export const LAMP = `package lamp

class Lamp {
    var lit: bool := false

    redefine tran {
        lit := true
    }
}

@VerificationCase
class LampNeverLit : Lamp {
    redefine prop {
        return AG !lit
    }
}

@VerificationCase
class LampCanLight : Lamp {
    redefine prop {
        return EF lit
    }
}
`

export function lineOf(text: string, line: string): number {
  const index = text.split('\n').indexOf(line)
  if (index < 0) {
    throw new Error(`no line '${line}' in the text`)
  }
  return index
}

export interface StatedCase {
  id: string
  line: number
  result: VerificationCaseResult
  validation: WitnessValidationResult
  documents: Readonly<Record<string, string>>
}

const LIT_TRACE: ReportTrace = {
  variables: [],
  initial: { state: 0, calls: [] },
  states: [
    { values: { 'root.lit': false }, properties: [] },
    { values: { 'root.lit': true }, properties: [] },
  ],
  steps: [
    { source: 0, target: 1, elapsed: 0, calls: [] },
  ],
  constants: [],
  absent: [],
}

export function reportFor(id: string, seed: ReportSeed): VerificationReport {
  return { ...reportOf(seed), verificationCase: id }
}

function witnessUriOf(id: string): string {
  return `file:///workspace/.artifacts/${id.replaceAll('::', '.')}/witness.semantifyr`
}

function witnessOf(id: string): string {
  return `witness of ${id}

var step: int := 0

contains root: ${id}

init {
    assume(step == 0)
    inline root.init()
    step := 1
}
`
}

export function validWitness(id: string): WitnessValidationResult {
  return { status: 'valid', message: null, portfolioId: null, report: reportFor(id, { verdict: 'Passed', backendId: 'theta', seconds: 0.4 }) }
}

export function statedCase(id: string, line: number, report: VerificationReport, validation: WitnessValidationResult): StatedCase {
  const witnessUri = report.trace === null ? null : witnessUriOf(id)
  return {
    id,
    line,
    result: { status: null, message: null, portfolioId: null, report, witnessUri, traceUri: null, errors: null },
    validation,
    documents: witnessUri === null ? {} : { [witnessUri]: witnessOf(id) },
  }
}

export function failing(id: string, line: number): StatedCase {
  return statedCase(id, line, reportFor(id, { verdict: 'Failed', backendId: 'theta', seconds: 1.2, soundness: 'UnderApproximating', trace: LIT_TRACE }), validWitness(id))
}

export function passing(id: string, line: number, trace: ReportTrace | null = LIT_TRACE): StatedCase {
  return statedCase(id, line, reportFor(id, { verdict: 'Passed', backendId: 'theta', seconds: 0.8, soundness: 'UnderApproximating', trace }), validWitness(id))
}

export const NEVER_LIT = 'LampNeverLit'
export const CAN_LIGHT = 'LampCanLight'

export const LAMP_CASES: readonly StatedCase[] = [
  failing(`lamp::${NEVER_LIT}`, lineOf(LAMP, `class ${NEVER_LIT} : Lamp {`)),
  passing(`lamp::${CAN_LIGHT}`, lineOf(LAMP, `class ${CAN_LIGHT} : Lamp {`)),
]
