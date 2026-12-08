import { useState } from 'react'
import styled, { css } from 'styled-components'

import { useGetVesselActivityQuery } from '../api/api'
import type { VesselPortVisit } from '../api/types'
import { COLORS } from '../theme'
import { formatDate } from './texts'

const GFW_URL = 'https://globalfishingwatch.org'
/** The port calls shown before "Voir les N escales" */
const SHOWN_VISITS = 5

/**
 * What a vessel did over the last 12 months, from its positions (AIS) on Global Fishing Watch: its latest port calls;
 * its fishing grounds are drawn on the map. Most vessels under 15 m carry no AIS: they have nothing.
 */
export function VesselActivity({ cfr, isInCard = false }: { cfr: string; isInCard?: boolean }) {
  const { data, isError, isLoading } = useGetVesselActivityQuery(cfr)
  const [areAllVisitsShown, setAreAllVisitsShown] = useState(false)

  if (isLoading) {
    return (
      <Block $isInCard={isInCard} aria-busy>
        Chargement de son activité…
      </Block>
    )
  }
  if (isError || !data?.isEnabled) {
    return <Block $isInCard={isInCard}>Activité indisponible pour le moment.</Block>
  }
  if (data.cells.length === 0 && data.fishingEvents.length === 0 && data.portVisits.length === 0) {
    return (
      <Block $isInCard={isInCard}>
        Aucune position AIS de ce navire ces 12 derniers mois. L’AIS n’est obligatoire qu’à partir de 15&nbsp;m : la
        plupart des petits navires n’en ont pas.
        {data.syncedOn && <Source syncedOn={data.syncedOn} />}
      </Block>
    )
  }

  return (
    <Block $isInCard={isInCard}>
      {data.portVisits.length > 0 ? (
        <>
          <Heading>Dernières escales</Heading>
          <Visits $isStacked={isInCard}>
            {(areAllVisitsShown ? data.portVisits : data.portVisits.slice(0, SHOWN_VISITS)).map(visit => (
              <li key={visit.start}>
                <span>{visit.portName}</span>
                <time dateTime={visit.start}>{formatStay(visit)}</time>
              </li>
            ))}
          </Visits>
          {data.portVisits.length > SHOWN_VISITS && (
            <MoreButton onClick={() => setAreAllVisitsShown(!areAllVisitsShown)} type="button">
              {areAllVisitsShown ? 'Moins d’escales' : `Voir les ${data.portVisits.length} escales`}
            </MoreButton>
          )}
        </>
      ) : (
        <p>Aucune escale relevée ces 12 derniers mois.</p>
      )}
      <p>
        {data.fishingEvents.length > 0
          ? `Ses ${data.fishingEvents.length} traits de pêche des 12 derniers mois sont sur la carte, chacun à sa position.`
          : data.cells.length > 0
            ? 'Sa zone de pêche des 12 derniers mois est affichée sur la carte.'
            : 'Aucune pêche relevée ces 12 derniers mois.'}
      </p>
      {data.syncedOn && <Source syncedOn={data.syncedOn} />}
    </Block>
  )
}

function Source({ syncedOn }: { syncedOn: string }) {
  return (
    <Note>
      D’après ses positions AIS, sans le temps réel · à jour du {formatDate(syncedOn)} ·{' '}
      <a href={GFW_URL} rel="noopener" target="_blank">
        Powered by Global Fishing Watch
      </a>
    </Note>
  )
}

/** e.g. "20 nov.", "20 – 22 nov.", "depuis le 5 déc." while still at the port; with the year when not this year */
export function formatStay({ end, start }: Pick<VesselPortVisit, 'end' | 'start'>, now = new Date()): string {
  const startDate = new Date(start)
  const withYear = startDate.getFullYear() !== now.getFullYear()
  const format = (date: Date) =>
    date.toLocaleDateString('fr', {
      day: 'numeric',
      month: 'short',
      timeZone: 'Europe/Paris',
      ...(withYear ? { year: 'numeric' } : {})
    })
  if (!end) {
    return `depuis le ${format(startDate)}`
  }
  const from = format(startDate)
  const to = format(new Date(end))

  return from === to ? from : `${from} – ${to}`
}

/** In a card, a box below it; in a row, the continuation of the highlighted vessel, aligned with its name */
const Block = styled.div<{ $isInCard: boolean }>`
  background: ${COLORS.accentSoft};
  color: ${COLORS.ink};
  font-size: 12.5px;
  line-height: 1.45;

  ${({ $isInCard }) =>
    $isInCard
      ? css`
          margin: 2px 8px 8px;
          padding: 8px 9px;
          border-left: 3px solid ${COLORS.accent};
        `
      : css`
          padding: 2px 12px 12px 48px;
          box-shadow: inset 3px 0 0 ${COLORS.accent};
        `}

  p {
    margin: 6px 0 0;
  }
`

const Heading = styled.div`
  font-weight: 600;
`

/** In a card, too narrow for a port and its dates on one line, a timeline: the port, then its dates below */
const Visits = styled.ul<{ $isStacked: boolean }>`
  margin: 6px 0 0;
  padding: 0;
  list-style: none;

  li {
    display: flex;
    justify-content: space-between;
    gap: 8px;
  }

  span {
    min-width: 0;
    overflow-wrap: anywhere;
  }

  time {
    flex: none;
    color: ${COLORS.muted};
    font-variant-numeric: tabular-nums;
  }

  ${({ $isStacked }) =>
    $isStacked &&
    css`
      li {
        position: relative;
        flex-direction: column;
        gap: 0;
        padding: 0 0 6px 14px;
      }

      /* The dot of the call and the line to the previous one */
      li::before {
        position: absolute;
        top: 6px;
        left: 0;
        width: 7px;
        height: 7px;
        border-radius: 50%;
        background: ${COLORS.accent};
        content: '';
      }

      li:not(:last-child)::after {
        position: absolute;
        top: 13px;
        bottom: -6px;
        left: 3px;
        width: 1px;
        background: ${COLORS.accent};
        content: '';
        opacity: 0.4;
      }

      span {
        font-weight: 600;
      }

      time {
        font-size: 11.5px;
      }
    `}
`

const MoreButton = styled.button`
  min-height: 28px;
  padding: 0;
  border: none;
  background: transparent;
  color: ${COLORS.link};
  font: inherit;
  font-size: 12px;
  text-decoration: underline;
  text-underline-offset: 2px;
  cursor: pointer;
`

const Note = styled.p`
  color: ${COLORS.muted};
  font-size: 11px;

  a {
    color: ${COLORS.muted};
  }
`
