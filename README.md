# Open Vessel Photos

[![CI](https://github.com/louptheron/openvesselphotos/actions/workflows/ci.yml/badge.svg)](https://github.com/louptheron/openvesselphotos/actions/workflows/ci.yml)

A free, open-source library of vessel photos, searchable by **CFR** (EU fleet register) or **MMSI** (radio identity).

- a public site: search, vessel pages, photo contribution;
- a free JSON + image API, with no key: `/v1/cfr/FRA000123456.jpg`, `/v1/mmsi/227000101`, … (see `/docs`);
- a review queue (`/admin`) protected by a unique admin password.

Every photo is published only after review. Uploads are re-encoded as JPEG in 3 sizes (320 px, 800 px, full ≤ 1600
px), which also strips EXIF/GPS metadata.

## Stack

| Part     | Technology                                                                       |
| -------- | -------------------------------------------------------------------------------- |
| Backend  | Kotlin, Spring Boot 4, JPA, Flyway, hexagonal layout (`domain` / `infrastructure`) |
| Frontend | React 18, TypeScript, Vite, Redux Toolkit Query, styled-components                |
| Database | PostgreSQL (vessels, photos **and** image files, in `bytea`)                      |
| Tests    | JUnit + Testcontainers, Vitest                                                    |
| Lint     | ktlint, oxlint, Prettier, `tsc`                                                   |

The jar serves both the API (`/v1/**`) and the built React app: one process, one database, nothing else to host.
Images live in PostgreSQL so that the containers stay stateless.

```
backend/src/main/kotlin/org/openvesselphotos/
├── domain/            entities, use cases (one class, one `execute`), repository interfaces
├── infrastructure/    REST controllers, JPA repositories, image processing
└── config/            database URL, admin authentication, CORS, React routes
frontend/src/
├── api/               RTK Query endpoints and types
├── components/        layout, shared UI
└── features/          Home, Vessel, Contribute, Docs, Admin
```

## Development

Requirements: JDK 21, Node 24, Docker. Run `make` to list all commands.

```sh
make install-front   # frontend dependencies
make run-back        # PostgreSQL (Docker, port 5433) + API on http://localhost:8880
make run-front       # React app on http://localhost:3000 (proxies /v1 to the API)
```

`make run-back` reads its variables from `backend/.env.local.defaults` (admin password: `admin`),
overridden by an optional `.env` file at the root. The database uses port 5433.

```sh
make test            # backend (ktlint + tests, needs Docker for Testcontainers) and frontend checks
make lint-back       # format backend code
make lint-front      # fix and format frontend code
make run-app-docker  # production image + database, on http://localhost:8880
```

## CI

GitHub Actions, on every pull request and on `main`:

- `ci.yml`: backend lint and tests (`make test-back`), frontend lint and tests (`make test-front`), the build as on
  Scalingo (`npm run scalingo-postbuild` then `./gradlew stage`) and the Docker image, in parallel.
- `security.yml`: Trivy scans the Docker image (OS packages and Java dependencies) on `main` and every week; results
  are in the repository's Security tab.
- Dependabot opens monthly grouped updates for GitHub Actions, Gradle, npm and the Docker base images.

## Configuration

Variables are listed in `backend/.env.example`.

| Variable                                          | Default                    | Description                                         |
| ------------------------------------------------- | -------------------------- | --------------------------------------------------- |
| `SCALINGO_POSTGRESQL_URL`, `DATABASE_URL`         | _(set by Scalingo)_        | Database URL, take precedence over the next one     |
| `OPENVESSELPHOTOS_DATABASE_URL`                   | _(required otherwise)_     | `postgresql://user:password@host:port/db` or `jdbc:` |
| `OPENVESSELPHOTOS_DATABASE_HIKARI_MAX_POOL_SIZE`  | `5`                        | Database connections per container                  |
| `OPENVESSELPHOTOS_PUBLIC_URL`                     | _(requested host)_         | Canonical base URL, e.g. `https://example.org`      |
| `OPENVESSELPHOTOS_PORTS_PUBLIC_URL`               | _(`ports.localhost` only)_ | Domain of the ports site, see below                 |
| `OPENVESSELPHOTOS_GFW_TOKEN`                      | _(empty: disabled)_        | Global Fishing Watch API token, see below           |
| `OPENVESSELPHOTOS_INDEXNOW_KEY`                   | _(empty: disabled)_        | IndexNow key (8–128 letters, digits, dashes)        |
| `OPENVESSELPHOTOS_ADMIN_PASSWORD`                 | _(empty: admin disabled)_  | Unique password of `/admin`                         |
| `PORT`                                            | _(set by Scalingo)_        | HTTP port, takes precedence over the next one       |
| `OPENVESSELPHOTOS_SERVER_PORT`                    | `8880`                     | HTTP port                                           |
| `JAVA_OPTS`                                       |                            | Extra JVM options, override those of the `Procfile` |

The admin session is a signed, HttpOnly cookie valid 12 hours. Its key derives from the password: changing
`OPENVESSELPHOTOS_ADMIN_PASSWORD` signs everybody out. After 10 wrong passwords, an IP is locked out for 15 minutes.

### Vessels without photos

Vessels can exist before their first photo: their page then invites visitors to add one, and search engines index it
(`/sitemap.xml` is an index of `sitemap-vessels-N.xml` files of 10,000 vessels). Import them from the "Import vessels"
section of `/admin`:

- an export of the [EU fleet register](https://vessel-register.oceans-and-fisheries.ec.europa.eu/search-vessel) (CSV, current fleet of a
  country, "Export Data" → "Latest Event (All Data)", behind a CAPTCHA; columns `CFR`, `MMSI`, `Name of Vessel`, `External Marking`, `Place of Registration Name`, or `Vessel Name`,
  `Ext. Marking`, `Port Name` in older exports), or
- a CSV with the columns `cfr`, `mmsi`, `name`, `registration` (hull marking, e.g. `LO 752221`), `port`.

Existing vessels are never overwritten: only their missing name, registration and port are filled in, so an import can
be run again. The register's technical data (vessel type, year built, length, main engine power, gross tonnage, main
and other gears as FAO codes, radio call sign) is the exception: a newer export replaces it, and vessel pages show it. Rows without a valid CFR or MMSI are skipped and reported. Vessels whose last event in the register is a
retirement (`RET`), a destruction (`DES`) or an export (`EXP`) are no longer in the fleet and are not imported: use the
"Latest Event" export (one line per vessel), not "Full History".

The register changes every working day. The weekly "Reference data" workflow reads the latest events of the French
vessels from the API behind the register's search page and opens an issue (label `reference-data`) when at least 20
vessels entered or left the fleet since the last import shown in production (`registerImportedOn` of
`/v1/ports/data-quality`), or when that import is 90 days old. It needs the repository secret `FLEET_REGISTER_API_KEY`:
the `x-api-key` header of the `graphql` requests of the search page (browser developer tools), to replace when it
expires.

### Imported photos

Openly licensed photos found elsewhere (Wikimedia Commons, Flickr) can be published without review from the "Import
photos" section of `/admin`, with a CSV of the columns `mmsi` and/or `cfr`, `vessel_name`, `author`, `licence` (SPDX
identifier or label, e.g. `CC-BY-SA-3.0` or `CC BY-SA 3.0`), `file_page` (the page of the original photo, linked from
its credit), `image_1600_url` and, optionally, `date`. The images are downloaded from `wikimedia.org` and
`staticflickr.com` only, one at a time and in the background (under a second per photo); `/admin` shows the progress.
Photos are recognized by their `file_page`, so a file can be sent again after an interruption without duplicates.

### Statistics

`/admin/stats` shows how the photos and the API are used over the last 7 days to a year: photo views by the site that
shows them (the host of the `Referer` header sent with an `<img>`), API calls by API key (a key sent with a GET request
is optional, but identifies the caller), and the API keys used. Counts are aggregated per day, without IP addresses or
any other personal data, kept in memory and saved every minute. Photos are cached for a day by browsers, so a visitor
seeing the same photo again that day is not counted twice.

### API keys

`GET` requests are open. `POST` requests to the public API need an API key in the `x-api-key` header
(`ApiKeyCheckFilter`), except those from the website's own forms: browsers mark them as same-origin
(`Sec-Fetch-Site`), and a key cannot be hidden in frontend code.

Anyone can request a key at `/api-key`. Requests appear in the "API keys" tab of `/admin`: approving one creates the key
and shows it once, with a ready-made email to send it (there is no email sending in the app). Only its SHA-256 hash is
stored. Keys can be revoked there, and photos sent with a key show its name in the review queue.

### Rate limits

In-memory counters per container (`RateLimitFilter`), adjustable with environment variables:

| Requests                                   | Default limit          | Variable                                               |
| ------------------------------------------ | ---------------------- | ------------------------------------------------------ |
| `GET /v1/**`                               | 600 per minute per IP  | `OPENVESSELPHOTOS_RATE_LIMIT_READS_PER_MINUTE`          |
| `POST /v1/**` without key (website forms)  | 20 per hour per IP     | `OPENVESSELPHOTOS_RATE_LIMIT_WRITES_PER_HOUR`           |
| `POST /v1/**` with an API key              | 1,000 per hour per key | `OPENVESSELPHOTOS_RATE_LIMIT_API_KEY_WRITES_PER_HOUR`   |
| `POST /v1/api-key-requests`                | 5 per hour per IP      | `OPENVESSELPHOTOS_RATE_LIMIT_API_KEY_REQUESTS_PER_HOUR` |
| `POST /v1/page-views` (the sites' pages)   | 600 per hour per IP    | `OPENVESSELPHOTOS_RATE_LIMIT_PAGE_VIEWS_PER_HOUR`       |

Above a limit, the API returns a `429` with `Retry-After`. With several containers, each counts separately.

The client IP is the TCP address, unless `OPENVESSELPHOTOS_CLIENT_IP_HEADER` names a header set by the proxy in front of
the app: on Scalingo, `X-Real-IP`. Never set it without such a proxy, or clients could choose their IP.

Behind Cloudflare's proxy (orange cloud), that address is a Cloudflare server: also set
`OPENVESSELPHOTOS_BEHIND_CLOUDFLARE=true`. The client IP is then the `CF-Connecting-IP` header, trusted only when the
request comes from one of [Cloudflare's addresses](https://www.cloudflare.com/ips/) (listed in `ClientIp`). A request
sent to the app's `*.scalingo.io` domain directly keeps its own address, so that header can't be used to dodge the rate
limits.

### Search engines

The backend serves the React app's `index.html` with, for each page, its title, description, canonical URL, Open Graph
tags, schema.org data (`ImageObject` with licence and credit for each photo) and a server-rendered copy of its content,
which React replaces once loaded (`PagesController`). Unknown vessels and pages return a real 404, search results are
`noindex`. `/sitemap.xml` lists every vessel page and its images, and the directory of each quartier d'immatriculation
with photos (`/vessels?port=…`, the only filtered directory indexed), each sitemap with the day it last changed;
`/robots.txt` points to it. `/feed.xml` (and `/fr/feed.xml`) is an Atom feed of the latest photos.

With a custom domain, set `OPENVESSELPHOTOS_PUBLIC_URL` so that canonical links never point to `*.scalingo.io`, and
submit `https://<domain>/sitemap.xml` and `https://<domain>/feed.xml` in Google Search Console. With
`OPENVESSELPHOTOS_INDEXNOW_KEY` set too (e.g. a UUID), the pages of vessels whose photos change are sent every minute to
the IndexNow search engines (Bing, Yandex…; not Google), which check the key at `/indexnow-key.txt`.

### Ports site

The same app serves a second website on its own domain: a map of the French fishing vessels by home port, in French
(`frontend/ports.html`, `frontend/src/ports/`). The backend tells the two sites apart by their host: on the host of
`OPENVESSELPHOTOS_PORTS_PUBLIC_URL`, `SiteHostFilter` forwards every page to `/_ports/…` (`PortsPagesController`, with
its own SEO metadata, `robots.txt` and `sitemap.xml`), while `/v1/**`, `/assets/**` and `/favicon.svg` are shared. No
page is served on both hosts: search engines see two distinct sites. Vessel pages and photos link to Open Vessel
Photos.

Its data comes from two CSV imports in `/admin`: the home ports of the vessels (`cfr`, `vessel_name`, `port_locode`,
`port_name`, `port_country`, `observations_total`, `observations_at_port`, `mean_distance_km`), which replaces them
all, then the positions of the ports on the map (`locode`, `latitude`, `longitude`). A third import sets the owners of the vessels
(`cfr`, `armateur`, `groupe`, `source`, a public link shown on the site). Each gear shows its impact rated by
[BLOOM](https://www.bloomassociation.org/wp-content/uploads/2020/03/BLOOM-Methodes-de-peche.pdf) and its carbon
footprint per kg landed from [The Shift Project & BLOOM](https://theshiftproject.org/app/uploads/2025/11/Bilan-des-emissions-carbone-de-la-peche-Rapport-final-BLOOM-x-Shift.pdf)
(`frontend/src/ports/gears.tsx`, `impacts.tsx`).

The sales of the fish auctions (criées) come from FranceAgriMer's yearly workbook "Ventes déclarées en halles à
marée" (`BIL-MER-VENTES_HAM-Axx.xlsm`). To refresh them, upload the new workbook as downloaded in `/admin` → "Ventes en
criée": it replaces all the sales (`AuctionSalesWorkbookParser`, which finds its tables by their labels and never runs
its macros). Each auction is matched to a port by its name; auctions named after their town or island are listed in
`ImportAuctionSales.ALIASES`, and the import reports the auctions left without a port.

The seasons of the species (the 12-month strips) come from FranceAgriMer's VISIONet series "Série mensuelle par
espèce" (`SCR-MER-mensuel-Axx-yy.csv`, linked from [data.gouv.fr](https://www.data.gouv.fr/datasets/serie-mensuelle-par-espece-produits-de-la-mer/)):
the sales of each species at each auction, month by month. Upload it as downloaded in `/admin` → "Saisons des criées",
after the workbook: it replaces all the monthly sales (`AuctionMonthlySalesCsvParser`). Each auction shows the average of
the complete years of the series; a species sold less than 10 t a year there shows its season in all French auctions
(from the workbook), in grey. The series names the species more finely than the workbook (`AuctionSeasons.match`): a
species of the series belongs to the workbook species its name starts with, except the ones of
`AuctionSeasons.DISTINCT_SPECIES` (e.g. the sole-perdrix is not a sole).

Each species shows the status of its stocks, from Ifremer's yearly "Bilan … du statut des ressources halieutiques"
(`backend/src/main/resources/ifremer/stock-status.csv`), and the EU TACs with France's quotas, from the Council's
regulation fixing the fishing opportunities and its amendments (`backend/src/main/resources/eu/fishing-opportunities.csv`).
Both are copied by hand: their headers say where from. Every Monday, the "Reference data" workflow
(`.github/scripts/check_reference_data.py`) looks for a new edition of the sources (EU Publications Office,
Ifremer's Archimer, FranceAgriMer's files and its monthly series, a new complete year) and opens an issue labelled `reference-data` with the steps to follow; close
it once the data is updated. An act of the EU that was reviewed, even when it changes none of the TACs shown, goes in the
`# checked:` line of the CSV. `ReferenceDataFreshnessUTests` fails the build once a file is a year behind.

With a [Global Fishing Watch](https://globalfishingwatch.org/our-apis/tokens) token (`OPENVESSELPHOTOS_GFW_TOKEN`,
non-commercial use, CC BY-NC 4.0), the map shows where the vessels fished over the last 12 months, for the trawls only:
the other French fishing vessels are mostly too small to carry AIS, and their maps would be nearly empty
(`GetFishingEffort`).

- All French vessels: tiles of Global Fishing Watch through `/v1/ports/fishing-effort/…`, so that the token never
  reaches browsers, kept in memory.
- The vessels of a port: in `/admin` → "Zones de pêche des ports", a background synchronisation finds each vessel of
  the ports site on Global Fishing Watch (by MMSI, call sign, then name) and stores its fishing hours by cell of 0.05°
  (`SyncFishingActivity`); `/v1/ports/{locode}/fishing-effort` sums them, drawn as a heatmap. To run again every month
  or so; `?port=FRLRT` synchronises one port.
- Each vessel: the same synchronisation stores its latest 10 port calls (`vessel_port_visits`) and its fishing events,
  each at its position (`vessel_fishing_events`). `/v1/ports/vessels/{cfr}/activity` gives them with its own cells
  (`GetVesselActivity`). On the ports site, "Activité AIS" in a vessel's item (`?navire=CFR`) lists its port calls and
  draws its fishing events as points instead of the port's grounds: area by duration, colour by date (latest darker and
  on top), drawn with WebGL, a heatmap of them when zoomed out. A timeline of its fishing hours per week, under the map,
  is their colour legend and shows the events of a period only. Its cells until it is synchronised again. Global Fishing Watch does not serve raw AIS positions or tracks: the events are the most precise
  data it gives. AIS is only mandatory from 15 m, and the data is as of the last synchronisation, not live.
- In `/admin` → "Ports d'attache par les escales", a background search gives a home port to the French vessels of the
  EU fleet register without one: the French port each visited most in a year (any port otherwise), when that port is
  on the map. Imported home ports take precedence (`FindHomePortsFromPortVisits`).
- In `/admin` → "Ports d'attache par les quartiers", the French vessels still without home port (mostly small ones,
  without AIS) get the port of their place of registration in the EU fleet register, their quartier maritime: the port
  of the map of the same name (or an alias), else the port most of the quartier's located vessels are based at
  (`FindHomePortsFromRegistration`). The coarsest source, flagged on the site: it never replaces another one, and is
  replaced by the imports and the Global Fishing Watch search. Run it after them; it lists the quartiers matched to no
  port, to add to its `ALIASES`.
- In `/admin` → "Vérifier les ports d'attache", a background check compares each imported home port with the port the
  vessel visited most in a year on Global Fishing Watch, and lists the disagreements (also as a CSV). It changes no
  home port (`CheckHomePorts`). In local development, open
`http://ports.localhost:3000` (`make run-front`) or `http://ports.localhost:8880`.

To put it online, add both domains to the Scalingo app (`scalingo --app openvesselphotos domains-add <domain>`, and
`www.<domain>`), point their DNS to it (`CNAME` to `openvesselphotos.osc-fr1.scalingo.io`, or `ALIAS` / CNAME
flattening for the apex), set `OPENVESSELPHOTOS_PORTS_PUBLIC_URL=https://<domain>`, and don't set a Scalingo canonical
domain: it would redirect the ports domain to the first one. `www.<domain>` is redirected to `<domain>` by the app.
Submit `https://<domain>/sitemap.xml` in Google Search Console, as a property of its own.

## Deployment on Scalingo

Scalingo builds with buildpacks, not Dockerfiles. `.buildpacks` chains the Node.js buildpack (the root `package.json`
builds the frontend) and the Gradle buildpack (`./gradlew stage` packages it in the jar). `Procfile` starts the jar,
`system.properties` selects Java 21.

```sh
scalingo create openvesselphotos --region osc-fr1
scalingo --app openvesselphotos scale web:1:S
scalingo --app openvesselphotos addons-add postgresql postgresql-starter-512
scalingo --app openvesselphotos env-set OPENVESSELPHOTOS_ADMIN_PASSWORD="$(openssl rand -base64 24)"
scalingo --app openvesselphotos env-set OPENVESSELPHOTOS_CLIENT_IP_HEADER=X-Real-IP
git push scalingo main
```

Flyway migrates the database at startup. The Docker image (`infra/docker/app/Dockerfile`) is for local use and self-hosting.

## Costs

The cheapest setup on Scalingo is one **S** container and a **Starter 512** database: €14.40 excl. VAT per 30 days
(€7.20 each, prices of October 2026). Containers can't scale to zero and there is no free database plan.

The app is sized for it:

- **256 MB of memory.** The `Procfile` (and the Dockerfile) set the JVM options: 96 MB heap, serial GC, small code
  cache. Tested under S limits (256 MB, 64 MB swap, 128 processes, ¼ CPU) with 3 simultaneous uploads of 24-megapixel
  photos: no error, at most 49 MB of swap. Without these options, the app is killed for lack of memory. Startup takes
  about 40 s on a quarter of a CPU.
- **Uploads are decoded at reduced resolution** (source subsampling) and **one at a time**, so a large photo never sits
  in memory at full size. Images over 100 megapixels are refused.
- **20 Tomcat threads and 3 database connections**: an S container allows 128 threads, Starter 512 allows 30
  connections.
- **Storage**: images are kept in PostgreSQL. Full size is capped at 1600 px (JPEG quality 82). Starter 512 includes
  10 GB, enough for roughly 20,000 photos (about 0.5 MB each, all sizes). Beyond, storage costs about €0.50 per GB
  per month. Rejected and removed photos are deleted.
- **Cache**: images are cached for a day by browsers and proxies, which spares the small container. A free CDN in
  front of the domain (e.g. Cloudflare) would serve most image requests without reaching it.

If the app gets slow or swaps a lot, move to M (€14.40) with `scalingo scale web:1:M` and
`JAVA_OPTS="-Xmx256m -XX:MaxMetaspaceSize=160m"`.

## API

See `/docs` on a running instance. In short:

| Method | Path                                         | Description                                   |
| ------ | -------------------------------------------- | --------------------------------------------- |
| GET    | `/v1/{cfr\|mmsi}/{key}`                       | Vessel, keys, published photos, history       |
| GET    | `/v1/{cfr\|mmsi}/{key}.jpg?size=320\|800\|full` | Main photo (default 800)                      |
| GET    | `/v1/{cfr\|mmsi}/{key}/photos/{n}.jpg`        | Photo `n`, same file under both keys          |
| GET    | `/v1/search?q=`                              | Search by name, CFR or MMSI prefix            |
| GET    | `/v1/vessels/recent`                         | Latest published vessels                      |
| GET    | `/v1/vessels?page=&flag=&port=&vesselType=&mainGear=` | All vessels with photos, by name, 100 a page, filtered |
| GET    | `/v1/vessels/filters`                        | Values of these filters, with their counts    |
| GET    | `/v1/export.json`                            | Whole dataset                                 |
| POST   | `/v1/{cfr\|mmsi}/{key}/photos`                | Contribute a photo (multipart), API key       |
| GET    | `/v1/submissions?contributorId=`             | A contributor's pending and reviewed photos, API key |
| POST   | `/v1/{cfr\|mmsi}/{key}/link`                  | Suggest the missing key                       |
| POST   | `/v1/{cfr\|mmsi}/{key}/photos/{n}/reports`    | Report a photo                                |
| POST   | `/v1/api-key-requests`                       | Request an API key (no key needed)            |

## Licence

Open Vessel Photos — Copyright © 2026 Loup Theron and contributors.

The code is free software: you can redistribute it and/or modify it under the terms of the
[GNU Affero General Public License](LICENSE), version 3 or (at your option) any later version. Anyone may run their
own instance; a modified version offered as a service must publish its source code too.

The photos are not covered by this licence: each one keeps the open licence chosen by its author (CC BY 4.0,
CC BY-SA 4.0 or CC0; photos imported from Wikimedia Commons or Flickr can also be under CC BY or CC BY-SA 1.0 to 3.0,
or in the public domain), shown with it on the site and in the API.

