import { describe, expect, it } from 'vitest'

import { formatFishingEvent } from './texts'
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

describe('formatFishingEvent', () => {
  it('gives the day of the event, in Paris time, and its duration', () => {
    expect(formatFishingEvent({ hours: 4.5, start: '2026-03-12T06:00:00Z' })).toEqual({
      day: '12 mars 2026',
      duration: '4 h 30 de pêche'
    })
    // 23:30 UTC is the next day in Paris
    expect(formatFishingEvent({ hours: 2, start: '2026-03-11T23:30:00Z' })).toEqual({
      day: '12 mars 2026',
      duration: '2 h de pêche'
    })
    expect(formatFishingEvent({ hours: 0.75, start: '2026-03-12T06:00:00Z' }).duration).toBe('45 min de pêche')
  })
})
