import { useRef, useState } from 'react'
import styled from 'styled-components'

import { COLORS, FONTS, RADIUS } from '../theme'
import { type FishingTimeline as Timeline, WEEK, formatRange, recencyColor, recencyOf, weekOf } from './fishingEvents'
import { formatNumber } from './texts'

const WIDTH = 288
const BARS_HEIGHT = 38
/** A week outside the chosen period */
const MUTED_BAR = '#CBD3D8'

type Props = {
  /** The week of the event under the pointer on the map, outlined */
  hoveredWeek: number | undefined
  onHoverWeek: (week: number | undefined) => void
  onRangeChange: (range: [number, number] | undefined) => void
  /** The chosen period, [start, end) in milliseconds; all of it when undefined */
  range: [number, number] | undefined
  timeline: Timeline
  /** Whose events they are: named on top, so that they are not taken for the port's */
  vesselName: string
}

/**
 * The fishing hours of the selected vessel week by week, the legend of the colours of its events on the map: dragging
 * across it shows the events of a period only, a click on a week that one only, a second click all of them.
 */
export function FishingTimeline({ hoveredWeek, onHoverWeek, onRangeChange, range, timeline, vesselName }: Props) {
  const svgRef = useRef<SVGSVGElement>(null)
  const [drag, setDrag] = useState<{ anchor: number; previous: [number, number] | undefined }>()
  const { from, to, weeks } = timeline
  const maxHours = Math.max(1, ...weeks.map(({ hours }) => hours))
  const step = WIDTH / weeks.length
  const xOf = (time: number) => ((time - from) / (to - from)) * WIDTH
  const shownHours = range
    ? weeks.filter(week => week.start >= range[0] && week.start < range[1]).reduce((sum, week) => sum + week.hours, 0)
    : timeline.totalHours

  const weekAt = (clientX: number): number => {
    const box = svgRef.current?.getBoundingClientRect()
    const ratio = box ? Math.min(0.9999, Math.max(0, (clientX - box.left) / box.width)) : 0

    return weekOf(from + ratio * (to - from))
  }

  return (
    <Wrapper aria-label={`Traits de pêche de ${vesselName} par semaine`}>
      <Title>
        <span>Traits de pêche</span>
        <strong>{vesselName}</strong>
      </Title>
      <Header>
        <strong>
          {range ? formatRange(range[0], range[1]) : formatRange(from, to)} · {formatNumber(Math.round(shownHours))}
          &nbsp;h
        </strong>
        {range && (
          <ResetButton onClick={() => onRangeChange(undefined)} type="button">
            Toute l’année
          </ResetButton>
        )}
      </Header>
      <svg
        ref={svgRef}
        aria-hidden
        height={BARS_HEIGHT + 14}
        onPointerDown={event => {
          event.currentTarget.setPointerCapture(event.pointerId)
          const week = weekAt(event.clientX)
          setDrag({ anchor: week, previous: range })
          onRangeChange(rangeOf(week, week))
        }}
        onPointerLeave={() => onHoverWeek(undefined)}
        onPointerMove={event => {
          const week = weekAt(event.clientX)
          if (drag) {
            onRangeChange(rangeOf(drag.anchor, week))
          } else {
            // Only a week with fishing: highlighting an empty one would fade all the events
            onHoverWeek(weeks.some(found => found.start === week && found.hours > 0) ? week : undefined)
          }
        }}
        onPointerUp={event => {
          const week = weekAt(event.clientX)
          // A second click on the only week shown shows them all again
          if (drag && week === drag.anchor && drag.previous?.[0] === week && drag.previous[1] === week + WEEK) {
            onRangeChange(undefined)
          }
          setDrag(undefined)
        }}
        viewBox={`0 0 ${WIDTH} ${BARS_HEIGHT + 14}`}
        width={WIDTH}
      >
        <line stroke={COLORS.panelBorder} x1={0} x2={WIDTH} y1={BARS_HEIGHT + 0.5} y2={BARS_HEIGHT + 0.5} />
        {weeks.map(week => {
          const height = week.hours > 0 ? Math.max(2, (week.hours / maxHours) * (BARS_HEIGHT - 2)) : 0
          const isInRange = !range || (week.start >= range[0] && week.start < range[1])

          return (
            <rect
              key={week.start}
              fill={isInRange ? recencyColor(recencyOf(week.start + WEEK / 2, timeline)) : MUTED_BAR}
              height={height}
              rx={Math.min(1.5, step / 4)}
              stroke={week.start === hoveredWeek ? COLORS.ink : 'none'}
              strokeWidth={1.5}
              width={Math.max(1, step - 1)}
              x={xOf(week.start) + 0.5}
              y={BARS_HEIGHT - height}
            />
          )
        })}
        {monthTicks(from, to).map(({ label, time }, index, ticks) => (
          <text
            key={time}
            fill={COLORS.muted}
            fontSize={10}
            textAnchor={index === 0 ? 'start' : index === ticks.length - 1 ? 'end' : 'middle'}
            x={xOf(time)}
            y={BARS_HEIGHT + 12}
          >
            {label}
          </text>
        ))}
      </svg>
      <Hint>
        Heures de pêche par semaine · glissez pour choisir une période · plus foncé&nbsp;: plus récent · plus
        gros&nbsp;: plus long
      </Hint>
    </Wrapper>
  )
}

/** From the earlier of two weeks to the end of the later one */
function rangeOf(a: number, b: number): [number, number] {
  return [Math.min(a, b), Math.max(a, b) + WEEK]
}

function formatMonth(time: number, withYear: boolean): string {
  return new Date(time).toLocaleDateString('fr', {
    month: 'short',
    timeZone: 'Europe/Paris',
    ...(withYear ? { year: 'numeric' } : {})
  })
}

/** Three months labelled, at the start, the middle and the end, e.g. "déc. 2025", "juin", "déc. 2026" */
function monthTicks(from: number, to: number): Array<{ label: string; time: number }> {
  if (to - from < 8 * WEEK) {
    return [{ label: formatMonth(from, true), time: from }]
  }

  return [
    { label: formatMonth(from, true), time: from },
    { label: formatMonth((from + to) / 2, false), time: (from + to) / 2 },
    { label: formatMonth(to - 1, true), time: to }
  ]
}

const Wrapper = styled.section`
  box-sizing: content-box;
  width: ${WIDTH}px;
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 8px 12px 7px;
  border: 1px solid ${COLORS.panelBorder};
  border-radius: ${RADIUS};
  background: ${COLORS.panel};
  color: ${COLORS.ink};
  font: 500 12px ${FONTS.sans};

  svg {
    cursor: ew-resize;
    touch-action: none;
    user-select: none;
  }
`

const Title = styled.h2`
  display: flex;
  flex-direction: column;
  margin: 0 0 2px;
  padding-bottom: 5px;
  border-bottom: 1px solid ${COLORS.divider};

  span {
    color: ${COLORS.muted};
    font-size: 10.5px;
    font-weight: 600;
    letter-spacing: 0.06em;
    text-transform: uppercase;
  }

  strong {
    overflow: hidden;
    font: 700 14px ${FONTS.sans};
    text-overflow: ellipsis;
    white-space: nowrap;
  }
`

const Header = styled.div`
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;

  strong {
    font-weight: 600;
  }
`

const ResetButton = styled.button`
  padding: 0;
  border: 0;
  background: none;
  color: ${COLORS.link};
  font: inherit;
  text-decoration: underline;
  white-space: nowrap;
  cursor: pointer;

  &:hover {
    color: ${COLORS.linkHover};
  }
`

const Hint = styled.span`
  color: ${COLORS.muted};
  font-size: 11px;
  font-weight: 400;
`
