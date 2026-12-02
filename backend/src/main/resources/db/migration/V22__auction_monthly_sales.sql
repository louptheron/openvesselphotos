-- Monthly sales of each species at each fish auction, from FranceAgriMer's VISIONet series "Série mensuelle par
-- espèce" (SCR-MER-mensuel-Axx-yy.csv): the season of each species at the auction of a port. Replaced by each import.
-- species is as named in the CSV (e.g. "BAR COMMUN OU EUROPEEN"), matched to the species of the yearly workbook when read.
CREATE TABLE auction_monthly_sales (
    auction     VARCHAR(100) NOT NULL,
    -- The port of the auction, matched by name at import; NULL when no port matched
    port_locode VARCHAR(10),
    species     VARCHAR(100) NOT NULL,
    year        INTEGER NOT NULL,
    month       SMALLINT NOT NULL,
    quantity_t  NUMERIC(12, 3) NOT NULL
);

CREATE INDEX auction_monthly_sales_port_locode ON auction_monthly_sales (port_locode);
