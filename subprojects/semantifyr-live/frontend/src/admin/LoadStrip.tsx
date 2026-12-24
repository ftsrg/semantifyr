/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import type React from 'react'

import type { AdminLoadResponse } from '../lib/api'
import { durationLabel } from './adminView'

interface FigureProps {
  label: string
  value: number | string
  against?: string
}

function Figure({ label, value, against }: FigureProps): React.JSX.Element {
  return (
    <div className="admin-figure">
      <span className="section-label">{label}</span>
      <span className="admin-figure-value">
        {value}
        {against === undefined ? null : <span className="admin-figure-against">{` ${against}`}</span>}
      </span>
    </div>
  )
}

export function LoadStrip({ load }: { load: AdminLoadResponse }): React.JSX.Element {
  return (
    <section className="admin-load" aria-label="Load">
      <Figure label="Sessions" value={load.activeSessions} against={`of ${load.maxSessions}`} />
      <Figure label="Verifications running" value={load.runningVerifications} against={`of ${load.verificationPermits} permits`} />
      <Figure label="Verifications queued" value={load.queuedVerifications} against={load.queuedVerifications === 0 ? '' : 'waiting for a permit'} />
      <Figure label="Server uptime" value={durationLabel(load.uptime)} />
    </section>
  )
}
