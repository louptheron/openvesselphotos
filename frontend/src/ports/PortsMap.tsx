import Feature from 'ol/Feature'
import OlMap from 'ol/Map'
import Overlay from 'ol/Overlay'
import View from 'ol/View'
import Attribution from 'ol/control/Attribution'
import ScaleLine from 'ol/control/ScaleLine'
import Point from 'ol/geom/Point'
import VectorLayer from 'ol/layer/Vector'
import HeatmapLayer from 'ol/layer/Heatmap'
import WebGLTileLayer from 'ol/layer/WebGLTile'
import WebGLVectorLayer from 'ol/layer/WebGLVector'
import { fromLonLat, transformExtent } from 'ol/proj'
import VectorSource from 'ol/source/Vector'
import ImageTileSource from 'ol/source/ImageTile'
import type { FlatStyle, FlatStyleLike } from 'ol/style/flat'
import { Fill, Stroke, Style, Text } from 'ol/style'
import { MapboxVectorLayer } from 'ol-mapbox-style'
import { createPortal } from 'react-dom'
import { forwardRef, useEffect, useImperativeHandle, useMemo, useRef, useState } from 'react'
import styled from 'styled-components'

import type { FishingEffortPeriod, Port, PortFishingEffort, VesselFishingEvent } from '../api/types'
import { COLORS, FONTS, RADIUS as CORNER_RADIUS } from '../theme'
import { type GearFamily, countVessels } from './gears'
import { MOBILE_QUERY, PANEL_MARGIN, PANEL_WIDTH } from './layout'
import { FishingTimeline } from './FishingTimeline'
import { DAY, WEEK, recencyOf, recencyStops, toTimeline, weekOf } from './fishingEvents'
import { formatFishingEvent, formatNumber, vessels } from './texts'

/** Free vector tiles from OpenStreetMap data, no key needed (openfreemap.org) */
export const BASEMAP_STYLE_URL = 'https://tiles.openfreemap.org/styles/positron'
const PORT_ZOOM = 10.5
/** Half a cell of the fishing grounds, of 0.05° */
const HALF_CELL = 0.025
/** Port names are shown from this zoom level, the vessel counts of the biggest ports at any level */
const LABEL_ZOOM = 8.5

export type VesselFishingEffort = {
  /** [longitude, latitude, hours of fishing] of each cell of 0.05° */
  cells: [number, number, number][]
  /** Its fishing events at their positions, drawn instead of its cells when there are some */
  events: VesselFishingEvent[]
  name: string
}

export type MapPadding = [top: number, right: number, bottom: number, left: number]

export type PortsMapHandle = {
  /** [west, south, east, north] in degrees */
  fitExtent: (extent: [number, number, number, number]) => void
}

type Props = {
  /** Where the French vessels fish, from Global Fishing Watch, when enabled */
  fishingEffort?: FishingEffortPeriod | undefined
  /** Where the vessels of the selected port fished, drawn instead of the French vessels' */
  portFishingEffort?: PortFishingEffort | undefined
  /** Where the selected vessel fished, drawn instead of its port's, and zoomed to */
  vesselFishingEffort?: VesselFishingEffort | undefined
  /** Shows only the vessels using this family of gears */
  gear: GearFamily | undefined
  /** A port hovered in the panel, highlighted on the map */
  highlightedLocode?: string | undefined
  onSelect: (locode: string | undefined) => void
  /** The area hidden by the panel, so that the map centers what stays visible */
  padding: MapPadding
  ports: Port[]
  selectedLocode: string | undefined
}

/**
 * The ports on a vector basemap. The ports are drawn with WebGL: their size, color and hover state are computed on the
 * GPU from their vessel count and from style variables, so hovering or selecting a port only updates two variables.
 */
export const PortsMap = forwardRef<PortsMapHandle, Props>(function PortsMap(
  {
    fishingEffort,
    gear,
    highlightedLocode,
    portFishingEffort,
    onSelect,
    padding,
    ports,
    selectedLocode,
    vesselFishingEffort
  },
  handle
) {
  const elementRef = useRef<HTMLDivElement>(null)
  const effortLayerRef = useRef<WebGLTileLayer>(undefined)
  const portEffortSourceRef = useRef(new VectorSource<Feature<Point>>())
  const portEffortLayerRef = useRef<HeatmapLayer>(undefined)
  // Without spatial index, the features are drawn in the order they are added: the latest events last, on top
  const eventsSourceRef = useRef(new VectorSource<Feature<Point>>({ useSpatialIndex: false }))
  const eventsLayerRef = useRef<WebGLVectorLayer>(undefined)
  const [isEffortShown, setIsEffortShown] = useState(true)
  // OpenLayers moves the overlays' elements into the map: React renders into them through portals, never removing them
  const [tooltipElement] = useState(() => document.createElement('div'))
  const [pulseElement] = useState(() => document.createElement('div'))
  const mapRef = useRef<OlMap>(undefined)
  const portsLayerRef = useRef<WebGLVectorLayer>(undefined)
  const tooltipOverlayRef = useRef<Overlay>(undefined)
  const pulseOverlayRef = useRef<Overlay>(undefined)
  const sourceRef = useRef(new VectorSource<Feature<Point>>())
  const onSelectRef = useRef(onSelect)
  const selectedLocodeRef = useRef(selectedLocode)
  const [hovered, setHovered] = useState<Port>()
  const [hoveredEvent, setHoveredEvent] = useState<VesselFishingEvent>()
  // The period chosen on the timeline, for these events only: another vessel shows all of its own
  const [chosenRange, setChosenRange] = useState<{ events: VesselFishingEvent[]; range: [number, number] }>()
  // The week under the pointer on the timeline, whose events are highlighted
  const [timelineWeek, setTimelineWeek] = useState<number>()

  useEffect(() => {
    onSelectRef.current = onSelect
    selectedLocodeRef.current = selectedLocode
  }, [onSelect, selectedLocode])

  useImperativeHandle(handle, () => ({
    fitExtent: extent =>
      mapRef.current?.getView().fit(transformExtent(extent, 'EPSG:4326', 'EPSG:3857'), {
        duration: 700,
        maxZoom: PORT_ZOOM,
        padding: [24, 24, 24, 24]
      })
  }))

  useEffect(() => {
    if (!elementRef.current) {
      return undefined
    }
    const portsLayer = new WebGLVectorLayer({
      source: sourceRef.current,
      style: PORT_STYLE,
      variables: { hovered: '', selected: '' }
    })
    const labelsLayer = new VectorLayer({
      declutter: true,
      source: sourceRef.current,
      style: (feature, resolution) =>
        getLabelStyle(feature.get('port') as Port, feature.get('vesselCount') as number, resolution)
    })
    // Where the vessels fish, between the basemap and the ports
    // GFW draws the effort in one hue, its intensity in the alpha: recoloured here along a multi-hue ramp
    const effortLayer = new WebGLTileLayer({ style: { color: effortColor() }, visible: false })
    effortLayerRef.current = effortLayer
    // The fishing grounds of a port's vessels, from their cells
    const portEffortLayer = new HeatmapLayer({
      blur: 18,
      gradient: ['rgba(0, 0, 0, 0)', ...EFFORT_RAMP.map(([, color]) => color)],
      radius: 9,
      source: portEffortSourceRef.current,
      visible: false,
      weight: feature => feature.get('weight') as number
    })
    portEffortLayerRef.current = portEffortLayer
    // The fishing events of the selected vessel, each at its position, above the grounds; zoomed out, a heatmap of them
    // instead. Drawn on the GPU: choosing a period or hovering a week only updates variables
    const eventsLayer = new WebGLVectorLayer({
      minZoom: EVENTS_MIN_ZOOM,
      source: eventsSourceRef.current,
      style: EVENT_STYLE,
      variables: NO_EVENT_HIGHLIGHT,
      visible: false
    })
    eventsLayerRef.current = eventsLayer
    const tooltip = new Overlay({ element: tooltipElement, offset: [0, -18], positioning: 'bottom-center' })
    const pulse = new Overlay({ element: pulseElement, positioning: 'center-center', stopEvent: false })
    const map = new OlMap({
      controls: [new Attribution({ collapsible: true }), new ScaleLine({ bar: false, minWidth: 80 })],
      layers: [
        new MapboxVectorLayer({ styleUrl: BASEMAP_STYLE_URL }),
        effortLayer,
        portEffortLayer,
        eventsLayer,
        portsLayer,
        labelsLayer
      ],
      overlays: [tooltip, pulse],
      target: elementRef.current,
      view: new View({
        center: fromLonLat(METROPOLITAN_FRANCE_CENTER),
        maxZoom: 16,
        minZoom: 2,
        zoom: 5.6
      })
    })

    const portAt = (pixel: number[]): Port | undefined =>
      map.forEachFeatureAtPixel(pixel, feature => feature.get('port') as Port, {
        hitTolerance: 4,
        layerFilter: layer => layer === portsLayer
      })
    map.on('singleclick', event => onSelectRef.current(portAt(event.pixel)?.locode))
    map.on('pointermove', event => {
      if (event.dragging) {
        return
      }
      const port = portAt(event.pixel)
      setHovered(current => (current?.locode === port?.locode ? current : port))
      const fishingEvent = port
        ? undefined
        : map.forEachFeatureAtPixel(event.pixel, feature => feature.get('event') as VesselFishingEvent, {
            hitTolerance: 4,
            layerFilter: layer => layer === eventsLayer
          })
      setHoveredEvent(fishingEvent)
    })
    map.getViewport()?.addEventListener('pointerleave', () => {
      setHovered(undefined)
      setHoveredEvent(undefined)
    })

    mapRef.current = map
    // A cell of the port's fishing grounds is about 5 km wide: its spot follows the zoom, so that the cells merge
    const fitHeatmapToZoom = () => {
      const resolution = map.getView().getResolution()
      if (resolution) {
        const cellPixels = FISHING_CELL_METERS / resolution
        portEffortLayer.setRadius(Math.min(50, Math.max(4, cellPixels * 0.7)))
        portEffortLayer.setBlur(Math.min(60, Math.max(6, cellPixels * 0.8)))
      }
    }
    map.getView().on('change:resolution', fitHeatmapToZoom)
    fitHeatmapToZoom()
    portsLayerRef.current = portsLayer
    tooltipOverlayRef.current = tooltip
    pulseOverlayRef.current = pulse

    return () => map.setTarget(undefined)
  }, [pulseElement, tooltipElement])

  // Frames metropolitan France beside the panel on the first load, unless a port is selected
  const hasFramedRef = useRef(false)
  useEffect(() => {
    const view = mapRef.current?.getView()
    if (!view || hasFramedRef.current || ports.length === 0) {
      return
    }
    hasFramedRef.current = true
    mapRef.current?.updateSize()
    view.padding = [...padding]
    if (!selectedLocode) {
      view.fit(transformExtent(METROPOLITAN_FRANCE, 'EPSG:4326', 'EPSG:3857'), { padding: [32, 32, 32, 32] })
    }
  }, [padding, ports, selectedLocode])

  // With a gear filter, each port is sized by its vessels using that gear, and those without any are hidden
  useEffect(() => {
    sourceRef.current.clear()
    sourceRef.current.addFeatures(
      ports
        .filter(port => port.latitude !== null && port.longitude !== null)
        .map(port => ({ count: countVessels(port, gear), port }))
        .filter(({ count, port }) => count > 0 || port.locode === selectedLocodeRef.current)
        // The biggest ports first, below the smaller ones, which stay visible and clickable
        // oxlint-disable-next-line unicorn/no-array-sort
        .sort((a, b) => b.count - a.count)
        .map(
          ({ count, port }) =>
            new Feature({
              geometry: new Point(fromLonLat([port.longitude ?? 0, port.latitude ?? 0])),
              locode: port.locode,
              port,
              vesselCount: Math.max(count, 1),
              // A ring around the ports with a fish auction
              hasAuction: port.auction ? 1 : 0
            })
        )
    )
  }, [gear, ports])

  // The fishing grounds: of the French vessels, or of the vessels of the selected port; for the trawls only
  // A vessel's own grounds are drawn whatever its gear
  const isVesselEffortShown = Boolean(
    selectedLocode && (vesselFishingEffort?.cells.length || vesselFishingEffort?.events.length)
  )
  const isGearDrawn = isVesselEffortShown || !gear || (fishingEffort?.gearFamilies.includes(gear.id) ?? false)
  const isPortEffortShown = Boolean(selectedLocode && portFishingEffort) || isVesselEffortShown
  // A vessel's own fishing events, each at its position; its cells until it is synchronised again
  const vesselEvents =
    isVesselEffortShown && vesselFishingEffort?.events.length ? vesselFishingEffort.events : undefined
  const shownCells = isVesselEffortShown ? vesselFishingEffort?.cells : portFishingEffort?.cells
  const timeline = useMemo(() => (vesselEvents ? toTimeline(vesselEvents) : undefined), [vesselEvents])
  const range = chosenRange && chosenRange.events === vesselEvents ? chosenRange.range : undefined
  const setRange = (next: [number, number] | undefined) =>
    setChosenRange(next && vesselEvents ? { events: vesselEvents, range: next } : undefined)
  // Zoomed out, the heatmap of the events of the period: [longitude, latitude, hours] as the cells
  const rangeEvents = useMemo(
    () =>
      vesselEvents
        ?.filter(event => !range || (Date.parse(event.start) >= range[0] && Date.parse(event.start) < range[1]))
        .map(({ hours, latitude, longitude }): [number, number, number] => [longitude, latitude, hours]),
    [range, vesselEvents]
  )
  const heatmapCells = rangeEvents ?? shownCells
  useEffect(() => {
    const layer = effortLayerRef.current
    if (!layer) {
      return
    }
    if (!fishingEffort?.isEnabled || !isGearDrawn) {
      layer.setVisible(false)

      return
    }
    layer.setSource(
      new ImageTileSource({
        attributions: GFW_ATTRIBUTION,
        crossOrigin: 'anonymous',
        maxZoom: FISHING_EFFORT_MAX_ZOOM,
        url: `/v1/ports/fishing-effort/{z}/{x}/{y}.png${gear ? `?engin=${gear.id}` : ''}`
      })
    )
    layer.setVisible(isEffortShown && !isPortEffortShown)
  }, [fishingEffort?.isEnabled, gear, isEffortShown, isGearDrawn, isPortEffortShown])

  useEffect(() => {
    const source = portEffortSourceRef.current
    source.clear()
    const cells = heatmapCells ?? []
    // The square root keeps the less fished grounds visible next to the most fished ones, and a floor keeps a few hours
    // of fishing visible at all
    const maxWeight = Math.sqrt(Math.max(1, ...cells.map(([, , hours]) => hours)))
    source.addFeatures(
      cells.map(
        ([longitude, latitude, hours]) =>
          new Feature({
            geometry: new Point(fromLonLat([longitude, latitude])),
            weight: 0.25 + 0.75 * (Math.sqrt(hours) / maxWeight)
          })
      )
    )
    source.setAttributions(cells.length > 0 ? GFW_ATTRIBUTION : undefined)
    // With events, the heatmap only while zoomed out, the events themselves closer
    portEffortLayerRef.current?.setMaxZoom(vesselEvents ? EVENTS_MIN_ZOOM : Infinity)
    portEffortLayerRef.current?.setVisible(isEffortShown && isPortEffortShown && isGearDrawn)
  }, [heatmapCells, isEffortShown, isGearDrawn, isPortEffortShown, vesselEvents])

  // The events from the earliest to the latest, their position in it their index on the GPU
  const sortedEvents = useMemo(
    () =>
      (vesselEvents ?? [])
        .map(event => ({ event, time: Date.parse(event.start) }))
        // oxlint-disable-next-line unicorn/no-array-sort
        .sort((a, b) => a.time - b.time),
    [vesselEvents]
  )
  useEffect(() => {
    const source = eventsSourceRef.current
    source.clear()
    // The square root, as for the cells: an event of a few hours stays visible next to the longest ones
    const maxRoot = Math.sqrt(Math.max(1, ...sortedEvents.map(({ event }) => event.hours)))
    source.addFeatures(
      sortedEvents.map(
        ({ event, time }, index) =>
          new Feature({
            // In days, which a float of the GPU holds to the minute, unlike milliseconds
            day: time / DAY,
            event,
            geometry: new Point(fromLonLat([event.longitude, event.latitude])),
            index,
            recency: timeline ? recencyOf(time, timeline) : 1,
            size: EVENT_MIN_RADIUS + (EVENT_MAX_RADIUS - EVENT_MIN_RADIUS) * (Math.sqrt(event.hours) / maxRoot)
          })
      )
    )
    source.setAttributions(sortedEvents.length > 0 ? GFW_ATTRIBUTION : undefined)
    eventsLayerRef.current?.setVisible(isEffortShown && sortedEvents.length > 0)
  }, [isEffortShown, sortedEvents, timeline])

  // The event under the pointer, while the events are drawn
  const shownEvent =
    isEffortShown &&
    hoveredEvent &&
    vesselEvents?.includes(hoveredEvent) &&
    (!range || (Date.parse(hoveredEvent.start) >= range[0] && Date.parse(hoveredEvent.start) < range[1]))
      ? hoveredEvent
      : undefined
  const shownEventIndex = useMemo(
    () => (shownEvent ? sortedEvents.findIndex(({ event }) => event === shownEvent) : -1),
    [shownEvent, sortedEvents]
  )

  // The period, the week hovered on the timeline and the event under the pointer, as variables of the GPU's style
  useEffect(() => {
    eventsLayerRef.current?.updateStyleVariables({
      fromDay: range ? range[0] / DAY : -Infinity,
      hoveredIndex: shownEventIndex,
      isWeekHighlighted: timelineWeek === undefined ? 0 : 1,
      toDay: range ? range[1] / DAY : Infinity,
      weekFrom: timelineWeek === undefined ? 0 : timelineWeek / DAY,
      weekTo: timelineWeek === undefined ? 0 : (timelineWeek + WEEK) / DAY
    })
  }, [range, shownEventIndex, timelineWeek])

  // Zooms to the grounds of the selected vessel, once each
  const vesselPositions = useMemo(
    () =>
      isVesselEffortShown
        ? ((vesselFishingEffort?.events.length
            ? vesselFishingEffort.events.map(({ latitude, longitude }) => [longitude, latitude])
            : vesselFishingEffort?.cells.map(([longitude, latitude]) => [longitude, latitude])) ?? [])
        : [],
    [isVesselEffortShown, vesselFishingEffort]
  )
  useEffect(() => {
    if (vesselPositions.length === 0) {
      return
    }
    const longitudes = vesselPositions.map(([longitude]) => longitude ?? 0)
    const latitudes = vesselPositions.map(([, latitude]) => latitude ?? 0)
    mapRef.current
      ?.getView()
      .fit(
        transformExtent(
          [
            Math.min(...longitudes) - HALF_CELL,
            Math.min(...latitudes) - HALF_CELL,
            Math.max(...longitudes) + HALF_CELL,
            Math.max(...latitudes) + HALF_CELL
          ],
          'EPSG:4326',
          'EPSG:3857'
        ),
        { duration: 700, maxZoom: PORT_ZOOM - 1, padding: [24, 24, 24, 24] }
      )
  }, [vesselPositions])

  // The port under the pointer, or the one hovered in the panel's list
  const shown = useMemo(
    () => hovered ?? ports.find(port => port.locode === highlightedLocode),
    [highlightedLocode, hovered, ports]
  )

  useEffect(() => {
    portsLayerRef.current?.updateStyleVariables({ hovered: shown?.locode ?? '' })
    tooltipOverlayRef.current?.setPosition(
      shown && shown.locode !== selectedLocode
        ? positionOf(shown)
        : shownEvent
          ? fromLonLat([shownEvent.longitude, shownEvent.latitude])
          : undefined
    )
  }, [selectedLocode, shown, shownEvent])

  useEffect(() => {
    mapRef.current?.getViewport()?.style.setProperty('cursor', hovered ? 'pointer' : shownEvent ? 'help' : '')
  }, [hovered, shownEvent])

  useEffect(() => {
    const view = mapRef.current?.getView()
    if (view) {
      view.padding = [...padding]
    }
  }, [padding])

  // Flies to the selected port, unless it is in view already at a close zoom
  useEffect(() => {
    portsLayerRef.current?.updateStyleVariables({ selected: selectedLocode ?? '' })
    const port = ports.find(found => found.locode === selectedLocode)
    const position = port ? positionOf(port) : undefined
    pulseOverlayRef.current?.setPosition(position)
    const map = mapRef.current
    if (!map || !position) {
      return
    }
    const view = map.getView()
    const isInView = (view.getZoom() ?? 0) >= PORT_ZOOM - 1.5 && isVisible(map, position, padding)
    if (!isInView) {
      view.animate({ center: position, duration: 900, zoom: Math.max(view.getZoom() ?? 0, PORT_ZOOM) })
    }
  }, [padding, ports, selectedLocode])

  const zoomBy = (delta: number) => {
    const view = mapRef.current?.getView()
    view?.animate({ duration: 250, zoom: (view.getZoom() ?? 0) + delta })
  }

  return (
    <>
      <MapElement aria-label="Carte de la pêche française" ref={elementRef} role="application" />
      <Controls>
        <ControlGroup>
          <ControlButton aria-label="Zoomer" onClick={() => zoomBy(1)} title="Zoomer" type="button">
            <svg
              aria-hidden
              fill="none"
              height="18"
              stroke="currentColor"
              strokeWidth="2"
              viewBox="0 0 24 24"
              width="18"
            >
              <path d="M12 5v14M5 12h14" strokeLinecap="round" />
            </svg>
          </ControlButton>
          <ControlButton aria-label="Dézoomer" onClick={() => zoomBy(-1)} title="Dézoomer" type="button">
            <svg
              aria-hidden
              fill="none"
              height="18"
              stroke="currentColor"
              strokeWidth="2"
              viewBox="0 0 24 24"
              width="18"
            >
              <path d="M5 12h14" strokeLinecap="round" />
            </svg>
          </ControlButton>
        </ControlGroup>
        <ControlGroup>
          <ControlButton
            aria-label="Recentrer sur la France"
            onClick={() =>
              mapRef.current?.getView().fit(transformExtent(METROPOLITAN_FRANCE, 'EPSG:4326', 'EPSG:3857'), {
                duration: 700,
                padding: [32, 32, 32, 32]
              })
            }
            title="Recentrer sur la France"
            type="button"
          >
            <svg
              aria-hidden
              fill="none"
              height="18"
              stroke="currentColor"
              strokeWidth="2"
              viewBox="0 0 24 24"
              width="18"
            >
              <circle cx="12" cy="12" r="4" />
              <path d="M12 2v3M12 19v3M2 12h3M19 12h3" strokeLinecap="round" />
            </svg>
          </ControlButton>
        </ControlGroup>
        {fishingEffort?.isEnabled && (
          <ControlGroup>
            <ControlButton
              aria-label="Zones de pêche"
              aria-pressed={isEffortShown}
              data-active={isEffortShown}
              onClick={() => setIsEffortShown(!isEffortShown)}
              title={isEffortShown ? 'Masquer les zones de pêche' : 'Afficher les zones de pêche'}
              type="button"
            >
              <svg
                aria-hidden
                fill="none"
                height="18"
                stroke="currentColor"
                strokeWidth="1.8"
                viewBox="0 0 24 24"
                width="18"
              >
                <path d="M12 3 3 8l9 5 9-5-9-5Z" strokeLinejoin="round" />
                <path d="m3 13 9 5 9-5" strokeLinecap="round" strokeLinejoin="round" />
              </svg>
            </ControlButton>
          </ControlGroup>
        )}
      </Controls>
      {createPortal(
        <Tooltip>
          {!shown && shownEvent && <FishingEventTooltip event={shownEvent} />}
          {shown && (
            <>
              <strong>{shown.name}</strong>
              <span>
                {gear
                  ? `${vessels(countVessels(shown, gear))} · ${gear.label.toLowerCase()}`
                  : vessels(shown.vesselCount)}
              </span>
              {shown.auction && <AuctionLine>Criée · {formatTonnes(shown.auction.quantityTonnes)} vendues</AuctionLine>}
            </>
          )}
        </Tooltip>,
        tooltipElement
      )}
      {createPortal(<Pulse />, pulseElement)}
      {timeline && isEffortShown && (
        <TimelineCard>
          <FishingTimeline
            hoveredWeek={shownEvent ? weekOf(Date.parse(shownEvent.start)) : undefined}
            onHoverWeek={setTimelineWeek}
            onRangeChange={setRange}
            range={range}
            timeline={timeline}
            vesselName={vesselFishingEffort?.name ?? ''}
          />
        </TimelineCard>
      )}
      <Legend aria-label="Légende">
        <span>
          <i />
          Port d’attache
        </span>
        <span>
          <i data-auction />
          Port avec criée
        </span>
        {fishingEffort?.isEnabled && isEffortShown && (
          <span title="Activité de pêche, d’après les positions AIS des navires (Global Fishing Watch)">
            <b
              aria-hidden
              data-muted={
                !isVesselEffortShown && (!isGearDrawn || (isPortEffortShown && portFishingEffort?.trackedVessels === 0))
              }
            />
            {vesselEvents && vesselFishingEffort
              ? `Traits de pêche de ${vesselFishingEffort.name}, d’après son AIS`
              : isVesselEffortShown && vesselFishingEffort
                ? `Zone de pêche : ${vesselFishingEffort.name}, d’après son AIS, ${formatPeriod(fishingEffort)}`
                : !isGearDrawn
                  ? 'Zones de pêche : chalutiers seulement'
                  : isPortEffortShown
                    ? portFishingEffort?.trackedVessels
                      ? `Zones de pêche de ${vessels(portFishingEffort.trackedVessels)} suivi${portFishingEffort.trackedVessels > 1 ? 's' : ''} par AIS, ${formatPeriod(fishingEffort)}`
                      : 'Aucun navire de ce port suivi par AIS'
                    : gear
                      ? `Zones de pêche, ${formatPeriod(fishingEffort)} · ${gear.label.toLowerCase()}`
                      : // Without a gear, all the French vessels tracked by AIS: mostly trawlers, the small vessels lacking AIS
                        `Zones de pêche des navires suivis par AIS (surtout des chalutiers), ${formatPeriod(fishingEffort)}`}
          </span>
        )}
      </Legend>
    </>
  )
})

function FishingEventTooltip({ event }: { event: VesselFishingEvent }) {
  const { day, duration } = formatFishingEvent(event)

  return (
    <>
      <strong>{day}</strong>
      <span>{duration}</span>
    </>
  )
}

const METROPOLITAN_FRANCE_CENTER = [2.4, 46.6]
/** [west, south, east, north] */
const METROPOLITAN_FRANCE: [number, number, number, number] = [-5.2, 41.3, 9.6, 51.1]

function positionOf(port: Port): number[] {
  return fromLonLat([port.longitude ?? 0, port.latitude ?? 0])
}

/** Whether a position is in the part of the map not hidden by the panel */
function isVisible(map: OlMap, position: number[], padding: MapPadding): boolean {
  const pixel = map.getPixelFromCoordinate(position)
  const size = map.getSize()
  if (!pixel || !size) {
    return false
  }
  const [x = 0, y = 0] = pixel
  const [width = 0, height = 0] = size

  return x > padding[3] + 40 && x < width - padding[1] - 40 && y > padding[0] + 40 && y < height - padding[2] - 40
}

/** Grows with the number of vessels, and a little with the zoom */
const RADIUS = [
  '*',
  ['interpolate', ['linear'], ['get', 'vesselCount'], 1, 4.5, 5, 7, 20, 11, 50, 16, 100, 22],
  ['interpolate', ['linear'], ['zoom'], 4, 0.85, 8, 1, 12, 1.35]
]

const IS_SELECTED = ['==', ['get', 'locode'], ['var', 'selected']]
const IS_HOVERED = ['==', ['get', 'locode'], ['var', 'hovered']]
const HAS_AUCTION = ['==', ['get', 'hasAuction'], 1]
/**
 * [GFW tile alpha, colour] stops, from the least to the most fished grounds: the site's blues (sky, sea, fleet charts),
 * short of the ink of the ports so that they stay readable on top
 */
const EFFORT_RAMP: Array<[number, string]> = [
  [0.1, 'rgba(207, 224, 234, 0.4)'],
  [0.3, 'rgba(143, 180, 201, 0.5)'],
  [0.5, 'rgba(79, 141, 179, 0.58)'],
  [0.7, 'rgba(45, 106, 146, 0.64)'],
  [1, 'rgba(28, 90, 128, 0.7)']
]

function effortColor() {
  return [
    'interpolate',
    ['linear'],
    ['band', 4],
    0,
    [0, 0, 0, 0],
    ...EFFORT_RAMP.flatMap(([stop, color]) => [stop, rgba(color)])
  ]
}

function rgba(color: string): number[] {
  return (color.match(/[\d.]+/g) ?? []).map(Number)
}

/** The ring of the ports with a fish auction */
export const AUCTION_COLOR = '#D99A1E'

const PORT_STYLE: FlatStyle = {
  'circle-fill-color': [
    'case',
    IS_SELECTED,
    COLORS.accent,
    IS_HOVERED,
    '#2A86C0',
    ['interpolate', ['linear'], ['get', 'vesselCount'], 1, '#5E93B5', 10, '#2D6A92', 40, '#0E4A6E', 80, '#0B2233']
  ],
  'circle-radius': ['case', IS_SELECTED, ['*', RADIUS, 1.15], IS_HOVERED, ['*', RADIUS, 1.12], RADIUS],
  'circle-stroke-color': ['case', IS_SELECTED, '#FFFFFF', HAS_AUCTION, AUCTION_COLOR, '#FFFFFF'],
  'circle-stroke-width': ['case', IS_SELECTED, 3, HAS_AUCTION, 3, 1.5]
} as FlatStyle

const labelStyles = new Map<string, Style[]>()

/** The vessel count inside the biggest ports, and the names of the ports when zoomed in */
function getLabelStyle(port: Port, count: number, resolution: number): Style[] {
  const showsName = resolution < RESOLUTION_OF_LABEL_ZOOM
  const showsCount = count >= 30 || (count >= 10 && resolution < RESOLUTION_OF_COUNT_ZOOM)
  const key = `${port.locode}-${count}-${showsName}-${showsCount}`
  const cached = labelStyles.get(key)
  if (cached) {
    return cached
  }
  const styles: Style[] = []
  if (showsCount) {
    styles.push(
      new Style({
        text: new Text({
          fill: new Fill({ color: COLORS.white }),
          font: `600 11px ${FONTS.sans}`,
          text: String(count)
        })
      })
    )
  }
  if (showsName) {
    styles.push(
      new Style({
        text: new Text({
          fill: new Fill({ color: COLORS.ink }),
          font: `600 13px ${FONTS.sans}`,
          offsetY: 10 + Math.sqrt(count) * 2,
          stroke: new Stroke({ color: 'rgba(255, 255, 255, 0.95)', width: 4 }),
          text: port.name,
          textBaseline: 'top'
        })
      })
    )
  }
  labelStyles.set(key, styles)

  return styles
}

/** Web Mercator resolution at the zoom level from which the port names are shown */
const RESOLUTION_OF_LABEL_ZOOM = 156543.03392804097 / 2 ** LABEL_ZOOM
const RESOLUTION_OF_COUNT_ZOOM = 156543.03392804097 / 2 ** 7

const MapElement = styled.div`
  position: absolute;
  inset: 0;
  background: #e8edf0;

  .ol-scale-line {
    right: 16px;
    bottom: 16px;
    left: auto;
    padding: 4px 8px;
    border-radius: ${CORNER_RADIUS};
    background: rgba(255, 255, 255, 0.85);
  }

  .ol-scale-line-inner {
    border-color: ${COLORS.muted};
    color: ${COLORS.muted};
    font: 500 11px ${FONTS.sans};
  }

  .ol-attribution {
    right: 16px;
    bottom: 48px;
    border-radius: ${CORNER_RADIUS};
    background: rgba(255, 255, 255, 0.85);
    font: 11px ${FONTS.sans};
  }

  .ol-attribution button {
    border-radius: ${CORNER_RADIUS};
    background: transparent;
    color: ${COLORS.muted};
  }

  @media (max-width: 760px) {
    .ol-scale-line {
      display: none;
    }

    .ol-attribution {
      top: 76px;
      right: 12px;
      bottom: auto;
    }
  }
`

const Controls = styled.div`
  position: absolute;
  top: 16px;
  right: 16px;
  z-index: 1;
  display: flex;
  flex-direction: column;
  gap: 8px;

  @media (max-width: 760px) {
    top: 12px;
    right: 12px;
  }
`

const ControlGroup = styled.div`
  display: flex;
  flex-direction: column;
  overflow: hidden;
  border: 1px solid ${COLORS.panelBorder};
  border-radius: ${CORNER_RADIUS};
  background: ${COLORS.panel};
`

const ControlButton = styled.button`
  display: grid;
  place-items: center;
  width: 40px;
  height: 40px;
  border: none;
  background: transparent;
  color: ${COLORS.ink};
  cursor: pointer;
  transition: background 0.15s;

  & + & {
    border-top: 1px solid ${COLORS.divider};
  }

  &:hover {
    background: ${COLORS.white};
  }

  &[data-active='true'] {
    background: ${COLORS.ink};
    color: ${COLORS.white};
  }
`

const Legend = styled.div`
  position: absolute;
  bottom: 16px;
  left: ${PANEL_WIDTH + PANEL_MARGIN * 2}px;
  z-index: 1;
  display: flex;
  gap: 14px;
  padding: 7px 12px;
  border: 1px solid ${COLORS.panelBorder};
  border-radius: ${CORNER_RADIUS};
  background: ${COLORS.panel};
  color: ${COLORS.ink};
  font: 500 12px ${FONTS.sans};

  span {
    display: flex;
    align-items: center;
    gap: 6px;
  }

  i {
    width: 12px;
    height: 12px;
    border: 1.5px solid ${COLORS.white};
    border-radius: 50%;
    background: #2d6a92;
    box-shadow: 0 0 0 1px rgba(11, 34, 51, 0.15);
  }

  i[data-auction] {
    border: 3px solid ${AUCTION_COLOR};
  }

  b[data-muted='true'] {
    opacity: 0.3;
  }

  b {
    width: 22px;
    height: 10px;
    border-radius: ${CORNER_RADIUS};
    background: linear-gradient(90deg, ${EFFORT_RAMP.map(([, color]) => color).join(', ')});
  }

  @media ${MOBILE_QUERY} {
    display: none;
  }
`

/** Above the legend, beside the panel */
const TimelineCard = styled.div`
  position: absolute;
  bottom: 56px;
  left: ${PANEL_WIDTH + PANEL_MARGIN * 2}px;
  z-index: 1;

  @media ${MOBILE_QUERY} {
    display: none;
  }
`

const AuctionLine = styled.span`
  color: #f3c46b !important;
`

const Tooltip = styled.div`
  display: flex;
  flex-direction: column;
  align-items: center;
  padding: 7px 12px;
  border-radius: ${CORNER_RADIUS};
  background: ${COLORS.ink};
  box-shadow: 0 1px 3px rgba(11, 34, 51, 0.25);
  color: ${COLORS.white};
  font: 12px ${FONTS.sans};
  white-space: nowrap;
  pointer-events: none;

  &:empty {
    display: none;
  }

  strong {
    font-size: 13px;
    font-weight: 600;
  }

  span {
    color: ${COLORS.inkSoft};
  }

  &::after {
    content: '';
    position: absolute;
    bottom: -5px;
    left: 50%;
    width: 10px;
    height: 10px;
    background: ${COLORS.ink};
    transform: translateX(-50%) rotate(45deg);
  }
`

/** A ring around the selected port */
const Pulse = styled.div`
  width: 44px;
  height: 44px;
  border: 2px solid ${COLORS.accent};
  border-radius: 50%;
  pointer-events: none;
`

/** e.g. "15 656 t" */
function formatTonnes(tonnes: number): string {
  return `${formatNumber(Math.round(tonnes))} t`
}

/** The width of a cell of the port's fishing grounds, 0.05° of latitude, in Web Mercator meters at French latitudes */
const FISHING_CELL_METERS = 8_000

/** Below this zoom, a heatmap of the selected vessel's events instead of the events themselves */
const EVENTS_MIN_ZOOM = 7

/** In pixels at zoom 9, of the shortest and of the longest fishing events of a vessel; smaller out, bigger in */
const EVENT_MIN_RADIUS = 3.5
const EVENT_MAX_RADIUS = 9

const NO_EVENT_HIGHLIGHT = {
  fromDay: -Infinity,
  hoveredIndex: -1,
  isWeekHighlighted: 0,
  toDay: Infinity,
  weekFrom: 0,
  weekTo: 0
}
const IS_HOVERED_EVENT = ['==', ['get', 'index'], ['var', 'hoveredIndex']]
const IS_IN_WEEK = ['all', ['>=', ['get', 'day'], ['var', 'weekFrom']], ['<', ['get', 'day'], ['var', 'weekTo']]]

/**
 * A fishing event: its area by its duration (radius by its square root), its colour by its date along RECENCY_RAMP,
 * translucent so that the most fished grounds read darker, with a white ring to tell the overlapping ones apart. Only
 * the events of the chosen period; those of the week hovered on the timeline stand out.
 */
const EVENT_STYLE = [
  {
    filter: ['all', ['>=', ['get', 'day'], ['var', 'fromDay']], ['<', ['get', 'day'], ['var', 'toDay']]],
    style: {
      'circle-fill-color': ['interpolate', ['linear'], ['get', 'recency'], ...recencyStops()],
      'circle-opacity': [
        'case',
        IS_HOVERED_EVENT,
        1,
        ['==', ['var', 'isWeekHighlighted'], 1],
        ['case', IS_IN_WEEK, 0.95, 0.12],
        0.72
      ],
      'circle-radius': [
        '*',
        ['get', 'size'],
        ['interpolate', ['linear'], ['zoom'], EVENTS_MIN_ZOOM, 0.55, 9, 1, 12, 1.5],
        ['case', IS_HOVERED_EVENT, 1.25, 1]
      ],
      'circle-stroke-color': ['case', IS_HOVERED_EVENT, COLORS.ink, COLORS.white],
      'circle-stroke-width': ['case', IS_HOVERED_EVENT, 2, 1.25]
    }
  }
] as FlatStyleLike

const GFW_ATTRIBUTION =
  'Zones de pêche : <a href="https://globalfishingwatch.org" rel="noopener" target="_blank">Powered by Global Fishing Watch</a>'

/** Beyond, the map enlarges the tiles of this zoom level: the data is not finer (see GetFishingEffort) */
const FISHING_EFFORT_MAX_ZOOM = 9

/** e.g. "nov. 2025 – oct. 2026": the end of the period is excluded */
function formatPeriod({ from, to }: FishingEffortPeriod): string {
  const format = (date: Date) => date.toLocaleDateString('fr', { month: 'short', year: 'numeric', timeZone: 'UTC' })
  const end = new Date(to)
  end.setUTCDate(0)

  return `${format(new Date(from))} – ${format(end)}`
}
