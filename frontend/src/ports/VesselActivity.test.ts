import { describe, expect, it } from 'vitest'

import { formatStay } from './VesselActivity'

describe('formatStay', () => {
  const now = new Date('2026-12-07T12:00:00Z')

  it('gives the days of the stay, in Paris time', () => {
    expect(formatStay({ end: '2026-11-22T04:00:00Z', start: '2026-11-20T16:00:00Z' }, now)).toBe('20 nov. – 22 nov.')
    // 23:30 UTC is the next day in Paris
    expect(formatStay({ end: '2026-11-21T06:00:00Z', start: '2026-11-20T23:30:00Z' }, now)).toBe('21 nov.')
  })

  it('tells a vessel still at the port, and the year of an older stay', () => {
    expect(formatStay({ end: null, start: '2026-12-05T08:00:00Z' }, now)).toBe('depuis le 5 déc.')
    expect(formatStay({ end: '2025-12-20T10:00:00Z', start: '2025-12-20T06:00:00Z' }, now)).toBe('20 déc. 2025')
  })
})
