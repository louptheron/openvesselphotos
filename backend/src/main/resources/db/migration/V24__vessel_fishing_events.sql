-- Where each vessel of the ports site fished over the last 12 months, event by event: its fishing events on Global
-- Fishing Watch, each at the position it gives (the model's estimate of a stretch of fishing, from AIS, not raw AIS
-- positions). Replaced for a vessel at each synchronisation; vessel_fishing_cells keeps the sums by cell for the ports.
CREATE TABLE vessel_fishing_events (
    cfr        VARCHAR(12) NOT NULL,
    latitude   NUMERIC(8, 5) NOT NULL,
    longitude  NUMERIC(8, 5) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ended_at   TIMESTAMP WITH TIME ZONE NOT NULL,
    hours      NUMERIC(7, 2) NOT NULL
);

CREATE INDEX vessel_fishing_events_cfr ON vessel_fishing_events (cfr);
