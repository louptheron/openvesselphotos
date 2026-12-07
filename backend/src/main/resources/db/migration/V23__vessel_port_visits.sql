-- The latest port calls of each vessel of the ports site, from its port visits on Global Fishing Watch (AIS). Replaced
-- for a vessel at each synchronisation.
CREATE TABLE vessel_port_visits (
    cfr        VARCHAR(12) NOT NULL,
    port_id    VARCHAR(100) NOT NULL,
    port_name  VARCHAR(200) NOT NULL,
    port_flag  VARCHAR(3),
    latitude   NUMERIC(8, 5) NOT NULL,
    longitude  NUMERIC(8, 5) NOT NULL,
    started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    ended_at   TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (cfr, started_at)
);

-- When the fishing activity and the port calls of the vessel were last synchronised; null before
ALTER TABLE gfw_vessels ADD COLUMN synced_on DATE;
