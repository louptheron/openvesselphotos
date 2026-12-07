import styled from 'styled-components'

import { useGetVesselActivityQuery } from '../api/api'
import type { VesselPortVisit } from '../api/types'
import { COLORS } from '../theme'
import { formatDate } from './texts'

const GFW_URL = 'https://globalfishingwatch.org'

/**
 * What a vessel did over the last 12 months, from its positions (AIS) on Global Fishing Watch: its latest port calls;
 * its fishing grounds are drawn on the map. Most vessels under 15 m carry no AIS: they have nothing.
 */
export function VesselActivity({ cfr, isInCard = false }: { cfr: string; isInCard?: boolean }) {
  const { data, isError, isLoading } = useGetVesselActivityQuery(cfr)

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
  if (data.cells.length === 0 && data.portVisits.length === 0) {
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
          <Visits>
            {data.portVisits.map(visit => (
              <li key={visit.start}>
                <span>{visit.portName}</span>
                <time dateTime={visit.start}>{formatStay(visit)}</time>
              </li>
            ))}
          </Visits>
        </>
      ) : (
        <p>Aucune escale relevée ces 12 derniers mois.</p>
      )}
      <p>
        {data.cells.length > 0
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

const Block = styled.div<{ $isInCard: boolean }>`
  margin: ${({ $isInCard }) => ($isInCard ? '0 6px 8px' : '0 12px 10px 48px')};
  padding: 8px 10px;
  border-left: 3px solid ${COLORS.accent};
  background: ${COLORS.accentSoft};
  color: ${COLORS.ink};
  font-size: 12.5px;
  line-height: 1.45;

  p {
    margin: 6px 0 0;
  }
`

const Heading = styled.div`
  font-weight: 600;
`

const Visits = styled.ul`
  margin: 4px 0 0;
  padding: 0;
  list-style: none;

  li {
    display: flex;
    justify-content: space-between;
    gap: 8px;
  }

  time {
    flex: none;
    color: ${COLORS.muted};
    font-variant-numeric: tabular-nums;
  }
`

const Note = styled.p`
  color: ${COLORS.muted};
  font-size: 11px;

  a {
    color: ${COLORS.muted};
  }
`
