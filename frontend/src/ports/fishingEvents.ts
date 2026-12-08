import type { VesselFishingEvent } from '../api/types'

export const DAY = 86_400_000
export const WEEK = 7 * DAY

/**
 * The colour of a fishing event by its date, from the oldest to the latest of the vessel's: one hue, light to dark, so
 * that the latest grounds stand out. The teal of Global Fishing Watch, apart from the navy of the ports; its lightest
 * step still clears the grey of the sea of the basemap (2.3:1).
 */
export const RECENCY_RAMP = ['#2B8F8A', '#117470', '#085854', '#023634'] as const

export type FishingWeek = {
  hours: number
  /** Monday 00:00 UTC, in milliseconds */
  start: number
}

/** The fishing hours of a vessel week by week, from the week of its first event to the week of its last */
export type FishingTimeline = {
  /** Start of the first week, in milliseconds */
  from: number
  /** End of the last week, in milliseconds */
  to: number
  totalHours: number
  weeks: FishingWeek[]
}

/** Monday 00:00 UTC of the week of a time, in milliseconds */
export function weekOf(time: number): number {
  const days = Math.floor(time / DAY)

  // 1 January 1970 was a Thursday
  return (days - ((days + 3) % 7)) * DAY
}

export function toTimeline(events: VesselFishingEvent[]): FishingTimeline | undefined {
  if (events.length === 0) {
    return undefined
  }
  const times = events.map(event => Date.parse(event.start))
  const first = weekOf(Math.min(...times))
  const last = weekOf(Math.max(...times))
  const weeks: FishingWeek[] = []
  for (let start = first; start <= last; start += WEEK) {
    weeks.push({ hours: 0, start })
  }
  events.forEach((event, index) => {
    const week = weeks[Math.round((weekOf(times[index] ?? 0) - first) / WEEK)]
    if (week) {
      week.hours += event.hours
    }
  })

  return { from: first, to: last + WEEK, totalHours: events.reduce((sum, { hours }) => sum + hours, 0), weeks }
}

/** Where a time sits in the timeline, from 0 (its start) to 1 (its end) */
export function recencyOf(time: number, timeline: Pick<FishingTimeline, 'from' | 'to'>): number {
  return Math.min(1, Math.max(0, (time - timeline.from) / (timeline.to - timeline.from)))
}

/** The colour of a recency along RECENCY_RAMP, as the map's WebGL style interpolates it */
export function recencyColor(recency: number): string {
  const steps = RECENCY_RAMP.length - 1
  const position = Math.min(1, Math.max(0, recency)) * steps
  const index = Math.min(steps - 1, Math.floor(position))
  const low = channels(RECENCY_RAMP[index] ?? RECENCY_RAMP[0])
  const high = channels(RECENCY_RAMP[index + 1] ?? RECENCY_RAMP[3])
  const ratio = position - index

  return `rgb(${low.map((value, channel) => Math.round(value + ((high[channel] ?? value) - value) * ratio)).join(', ')})`
}

/** The ramp's stops for a WebGL interpolate expression: 0, colour, 1/3, colour… */
export function recencyStops(): Array<number | string> {
  return RECENCY_RAMP.flatMap((color, index) => [index / (RECENCY_RAMP.length - 1), color])
}

/**
 * e.g. "3 mars – 12 juin 2026", the end excluded; with both years when they differ. In UTC, as the weeks are cut: the
 * end of a week, Sunday 23:59 UTC, is already Monday in Paris
 */
export function formatRange(from: number, to: number): string {
  const end = new Date(to - 1)
  const start = new Date(from)
  const options = { day: 'numeric', month: 'short', timeZone: 'UTC' } as const
  const isSameYear = start.getUTCFullYear() === end.getUTCFullYear()
  const startText = start.toLocaleDateString('fr', isSameYear ? options : { ...options, year: 'numeric' })

  return `${startText} – ${end.toLocaleDateString('fr', { ...options, year: 'numeric' })}`
}

function channels(hex: string): number[] {
  return [1, 3, 5].map(offset => Number.parseInt(hex.slice(offset, offset + 2), 16))
}
