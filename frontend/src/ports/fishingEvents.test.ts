import { describe, expect, it } from 'vitest'

import { RECENCY_RAMP, WEEK, formatRange, recencyColor, recencyOf, toTimeline, weekOf } from './fishingEvents'

const event = (start: string, hours: number) => ({ end: start, hours, latitude: 47.6, longitude: -4.4, start })

describe('weekOf', () => {
  it('gives the Monday 00:00 UTC of the week', () => {
    // Thursday 12 March 2026
    expect(new Date(weekOf(Date.parse('2026-03-12T15:00:00Z'))).toISOString()).toBe('2026-03-09T00:00:00.000Z')
    expect(new Date(weekOf(Date.parse('2026-03-09T00:00:00Z'))).toISOString()).toBe('2026-03-09T00:00:00.000Z')
    // Sunday
    expect(new Date(weekOf(Date.parse('2026-03-15T23:59:00Z'))).toISOString()).toBe('2026-03-09T00:00:00.000Z')
  })
})

describe('toTimeline', () => {
  it('sums the hours week by week, the empty weeks included', () => {
    const timeline = toTimeline([
      event('2026-03-10T06:00:00Z', 4),
      event('2026-03-12T06:00:00Z', 2.5),
      event('2026-03-25T06:00:00Z', 1)
    ])

    expect(timeline?.weeks.map(({ hours }) => hours)).toEqual([6.5, 0, 1])
    expect(timeline?.from).toBe(Date.parse('2026-03-09T00:00:00Z'))
    expect(timeline?.to).toBe(Date.parse('2026-03-23T00:00:00Z') + WEEK)
    expect(timeline?.totalHours).toBe(7.5)
  })

  it('gives nothing without events', () => {
    expect(toTimeline([])).toBeUndefined()
  })
})

describe('recency', () => {
  it('places a time in the timeline, and colours it along the ramp', () => {
    const span = { from: 0, to: 100 }

    expect(recencyOf(25, span)).toBe(0.25)
    expect(recencyOf(-5, span)).toBe(0)
    expect(recencyOf(500, span)).toBe(1)
    expect(recencyColor(0)).toBe('rgb(43, 143, 138)')
    expect(recencyColor(1)).toBe('rgb(2, 54, 52)')
    expect(RECENCY_RAMP).toHaveLength(4)
  })
})

describe('formatRange', () => {
  it('gives the days of a period, the end excluded', () => {
    expect(formatRange(Date.parse('2026-03-09T00:00:00Z'), Date.parse('2026-06-15T00:00:00Z'))).toBe(
      '9 mars – 14 juin 2026'
    )
    expect(formatRange(Date.parse('2025-12-08T00:00:00Z'), Date.parse('2026-02-02T00:00:00Z'))).toBe(
      '8 déc. 2025 – 1 févr. 2026'
    )
  })
})
