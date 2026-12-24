/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

import { render } from '@testing-library/react'
import { expect, it } from 'vitest'

import { StepsView } from '../../trace/StepsView'

it('marks an observed value the backend could not hold as absent at the start', () => {
  const { getAllByRole } = render(
    <StepsView
      trace={{
        variables: [],
        initial: { state: 0, calls: [] },
        states: [{ values: {}, properties: [] }, { values: {}, properties: [] }],
        steps: [{ source: 0, target: 1, elapsed: 0, calls: [] }],
        constants: [],
        absent: [{ self: 'root.lamp', property: 'example::Lamp::heat' }],
      }}
      witnessUri={null}
      traceUri={null}
      caseName="Case"
      verdict="failed"
      expandedStep={0}
      expandStep={() => {}}
      runtime={null}
      openTab={null}
      growing={false}
      wrapping={false}
    />,
  )
  const [start, step] = getAllByRole('listitem')

  expect(start?.textContent).toContain('root.lamp.heat() absent')
  expect(step?.textContent).not.toContain('absent')
})
