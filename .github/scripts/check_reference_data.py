#!/usr/bin/env python3
"""
Looks for new editions of the reference data of La Pêche française, which are copied or imported by hand:

- the EU TACs and France's quotas (backend/src/main/resources/eu/fishing-opportunities.csv): a regulation amending the
  one in use, a corrigendum, or the next regulation fixing the fishing opportunities in Union waters;
- the Ifremer stock statuses (backend/src/main/resources/ifremer/stock-status.csv): the next yearly "Bilan … du statut
  des ressources halieutiques";
- FranceAgriMer's auction sales ("Ventes déclarées en halles à marée"): the workbook of the year after the one shown in
  production, which is imported in /admin;
- the seasons of the auctions, FranceAgriMer's VISIONet "Série mensuelle par espèce" (CSV linked from data.gouv.fr,
  imported in /admin): a complete year after the last one shown in production, read from the CSV itself since its
  name only gives its first and last years, the last one often partial;
- the EU fleet register (French vessels), whose export is imported in /admin: the register changes every working day,
  so an issue is opened when enough vessels entered or left the French fleet since the last import shown in production,
  or when that import is old. The export needs a CAPTCHA, so the changes are read from the GraphQL API behind the
  register's search page, with its public API key in FLEET_REGISTER_API_KEY.

Each new edition is printed; with --open-issues, it opens one GitHub issue (label "reference-data") unless an issue
already exists for it, open or closed: closing the issue once the data is updated is enough. The acts of the EU already
reviewed are listed in the "# checked:" line of fishing-opportunities.csv, including those that change nothing shown.

Standard library only; needs the `gh` CLI and GH_TOKEN for --open-issues. Exits with 1 when a source can not be read,
so that a scheduled run fails visibly instead of finding nothing.
"""

import argparse
import datetime
import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request
import uuid
import xml.etree.ElementTree as ElementTree
from dataclasses import dataclass
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
RESOURCES = ROOT / "backend/src/main/resources"
EU_CSV = RESOURCES / "eu/fishing-opportunities.csv"
IFREMER_CSV = RESOURCES / "ifremer/stock-status.csv"

USER_AGENT = "openvesselphotos-reference-data-watch"
EU_SPARQL = "https://publications.europa.eu/webapi/rdf/sparql"
ARCHIMER_OAI = "https://archimer.ifremer.fr/oai/OAIHandler"
FRANCE_AGRIMER_FILES = "https://www.franceagrimer.fr/sites/default/files"
# The data.gouv.fr dataset of the monthly sales by auction and species: its resource links to the CSV on VISIONet, whose
# name changes with each edition (SCR-MER-mensuel-A20-25.csv)
FRANCE_AGRIMER_MONTHLY_DATASET = "https://www.data.gouv.fr/api/1/datasets/serie-mensuelle-par-espece-produits-de-la-mer/"
PRODUCTION_URL = os.environ.get("PRODUCTION_URL", "https://lapechefrancaise.com")
FLEET_REGISTER_SEARCH = "https://vessel-register.oceans-and-fisheries.ec.europa.eu/search-vessel"
FLEET_REGISTER_GRAPHQL = "https://appsync-api-fleet-europa.ocean-store.ec.europa.eu/graphql"
# The latest event of the most recently changed French vessels, one row each: about four months of events. More rows
# exceed the API's response size.
FLEET_REGISTER_ROWS = 1000
# Entries into and exits from the French fleet since the import that make it worth importing again
FLEET_REGISTER_MIN_ENTRIES_AND_EXITS = 20
# Past this age, any change is enough (mostly modifications of the technical data)
FLEET_REGISTER_MAX_AGE_DAYS = 90
FLEET_ENTRIES = {"CEN", "IMP"}
# As ImportVessels.OUT_OF_FLEET_EVENTS
FLEET_EXITS = {"RET", "DES", "EXP"}

LABEL = "reference-data"


class NotReady(Exception):
    """A source that can not be checked yet, e.g. before a deployment: a warning on pull requests, an error otherwise"""


@dataclass
class Finding:
    key: str
    title: str
    body: str


def http_get(url: str, data: bytes | None = None, headers: dict | None = None, timeout: int = 90) -> bytes:
    request = urllib.request.Request(url, data=data, headers={"User-Agent": USER_AGENT, **(headers or {})})
    with urllib.request.urlopen(request, timeout=timeout) as response:
        return response.read()


def exists(url: str) -> bool:
    request = urllib.request.Request(url, method="HEAD", headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=30) as response:
            return response.status == 200
    except urllib.error.HTTPError as error:
        if error.code == 404:
            return False
        raise


def metadata(path: Path) -> dict[str, str]:
    """The "# key: value" comments of a reference CSV"""
    values = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        match = re.match(r"^#\s*(\w+):\s*(.+)$", line)
        if match:
            values[match.group(1)] = match.group(2).strip()
    return values


def sparql(query: str) -> list[dict[str, str]]:
    body = urllib.parse.urlencode({"query": query}).encode()
    response = http_get(
        EU_SPARQL,
        data=body,
        headers={
            "Accept": "application/sparql-results+json",
            "Content-Type": "application/x-www-form-urlencoded",
        },
    )
    bindings = json.loads(response)["results"]["bindings"]
    return [{name: value["value"] for name, value in binding.items()} for binding in bindings]


def check_eu() -> list[Finding]:
    values = metadata(EU_CSV)
    regulation = re.search(r"/eli/reg/(\d{4})/(\d+)/", values["url"])
    if not regulation:
        raise ValueError(f"No regulation in the url of {EU_CSV.name}: {values['url']}")
    checked = set(values.get("checked", "").split())

    # The acts that amend the regulation in use, the corrigenda of it and of its amendments, and the next regulations
    # of the Council fixing the fishing opportunities in Union waters. Other seas (Baltic, Mediterranean) and the
    # fisheries agreements with third countries are left out.
    year = regulation.group(1)
    celex = f"3{year}R{int(regulation.group(2)):04d}"
    rows = sparql(
        f"""
        PREFIX cdm: <http://publications.europa.eu/ontology/cdm#>
        SELECT DISTINCT ?work ?celex ?date ?title WHERE {{
          ?base cdm:resource_legal_id_celex "{celex}"^^<http://www.w3.org/2001/XMLSchema#string> .
          {{
            {{ ?work cdm:resource_legal_amends_resource_legal ?base }}
            UNION {{ ?work cdm:resource_legal_corrects_resource_legal ?base }}
            UNION {{ ?work cdm:resource_legal_corrects_resource_legal ?amendment .
                    ?amendment cdm:resource_legal_amends_resource_legal ?base }}
          }} UNION {{
            ?work cdm:work_created_by_agent <http://publications.europa.eu/resource/authority/corporate-body/CONSIL> ;
                  cdm:work_has_resource-type <http://publications.europa.eu/resource/authority/resource-type/REG> ;
                  cdm:work_date_document ?adopted .
            FILTER(?adopted >= "{year}-01-01"^^<http://www.w3.org/2001/XMLSchema#date>)
            ?named cdm:expression_belongs_to_work ?work ;
                   cdm:expression_uses_language <http://publications.europa.eu/resource/authority/language/ENG> ;
                   cdm:expression_title ?name .
            FILTER(CONTAINS(LCASE(STR(?name)), "fixing") &&
                   CONTAINS(LCASE(STR(?name)), "fishing opportunities") &&
                   CONTAINS(LCASE(STR(?name)), "union waters"))
          }}
          ?work cdm:resource_legal_id_celex ?celex ;
                cdm:work_date_document ?date .
          ?expression cdm:expression_belongs_to_work ?work ;
                      cdm:expression_uses_language <http://publications.europa.eu/resource/authority/language/ENG> ;
                      cdm:expression_title ?title .
        }} ORDER BY ?date
        """
    )
    findings = []
    for row in rows:
        celex = row["celex"]
        if celex in checked:
            continue
        pdf = french_pdf(row["work"])
        findings.append(
            Finding(
                key=f"eu:{celex}",
                title=f"TAC et quotas : nouvel acte de l'UE {celex} ({row['date']})",
                body="\n".join(
                    [
                        f"**{row['title']}**",
                        "",
                        f"- EUR-Lex : https://eur-lex.europa.eu/legal-content/FR/TXT/?uri=CELEX:{celex}",
                        f"- PDF (Cellar, téléchargeable par script) : {pdf}" if pdf else "",
                        "",
                        "Pour mettre à jour `backend/src/main/resources/eu/fishing-opportunities.csv` :",
                        "",
                        "- [ ] `pdftotext -layout` sur le PDF, puis lister les codes TAC des tableaux qu'il remplace",
                        "- [ ] Les comparer aux `tac_code` du CSV ; corriger `tac_tonnes` / `france_tonnes` des lignes touchées"
                        " (un TAC sur deux régions a deux lignes)",
                        "- [ ] Pour un nouveau règlement annuel : changer `# year`, `# url` et l'en-tête, puis reprendre"
                        " toutes les lignes",
                        f"- [ ] Ajouter `{celex}` à la ligne `# checked:`, même si l'acte ne change aucun TAC affiché",
                        "- [ ] `./gradlew :backend:test`",
                    ]
                ),
            )
        )
    return findings


def french_pdf(work: str) -> str | None:
    rows = sparql(
        f"""
        PREFIX cdm: <http://publications.europa.eu/ontology/cdm#>
        SELECT ?item WHERE {{
          ?expression cdm:expression_belongs_to_work <{work}> ;
                      cdm:expression_uses_language <http://publications.europa.eu/resource/authority/language/FRA> .
          ?manifestation cdm:manifestation_manifests_expression ?expression ;
                         cdm:manifestation_type ?type .
          FILTER(STRSTARTS(STR(?type), "pdf"))
          ?item cdm:item_belongs_to_manifestation ?manifestation .
        }}
        """
    )
    return rows[0]["item"] if rows else None


# The filter of the register's search page, for the French fishing vessels at their latest event
FLEET_REGISTER_FILTER = {
    "flagStateOption": "selectedMemberStates",
    "flagState": ["FRA"],
    "vesselTypeOption": "allFishingVessels",
    "vesselType": [],
    "startPeriodDate": None,
    "endPeriodDate": None,
    "periodOption": "latestEvent",
    "vesselIdentifier": "",
    "eventType": [],
    "loaFrom": "",
    "loaTo": "",
    "gtFrom": "",
    "gtTo": "",
    "mainPowerFrom": "",
    "mainPowerTo": "",
    "publicAid": [],
    "constructionYearFrom": "",
    "constructionYearTo": "",
    "nationalLicence": "all",
    "vms": "all",
    "ircs": "all",
    "ers": "all",
    "ersExemption": "all",
    "ais": "all",
    "gearMain": [],
    "gearAux": [],
    "fleetSegmentOption": "other",
    "fleetSegment": [],
    "registrationPlace": [],
    "maritimeFront": [],
    "nuts": [],
}


def check_fleet_register(today: datetime.date) -> list[Finding]:
    quality = json.loads(http_get(f"{PRODUCTION_URL}/v1/ports/data-quality"))
    if not quality.get("registerImportedOn"):
        raise NotReady(f"No registerImportedOn in {PRODUCTION_URL}/v1/ports/data-quality: deploy the backend first")
    imported_on = datetime.date.fromisoformat(quality["registerImportedOn"])

    key = os.environ.get("FLEET_REGISTER_API_KEY")
    if not key:
        raise NotReady(
            "FLEET_REGISTER_API_KEY is not set: copy the x-api-key header of the graphql requests of "
            f"{FLEET_REGISTER_SEARCH} (browser developer tools) into the repository secret"
        )
    response = json.loads(
        http_get(
            FLEET_REGISTER_GRAPHQL,
            data=json.dumps(
                {
                    "query": """
                        query Latest($filter: SearchVesselFilter, $requestId: String!, $first: Int) {
                          SearchVesselQuery(filter: $filter, first: $first, orderBy: [event_start_date_desc],
                                            requestId: $requestId) {
                            list { countryCode identificationCfr vesselName eventTypeCode eventStartDate }
                          }
                        }
                    """,
                    "variables": {
                        "filter": FLEET_REGISTER_FILTER,
                        "requestId": str(uuid.uuid4()),
                        "first": FLEET_REGISTER_ROWS,
                    },
                }
            ).encode(),
            headers={"Content-Type": "application/json", "x-api-key": key},
        )
    )
    if response.get("errors") or not response.get("data"):
        # An expired API key also ends here: replace the repository secret
        raise RuntimeError(f"Fleet register API: {json.dumps(response.get('errors'))[:500]}")
    rows = response["data"]["SearchVesselQuery"]["list"]
    # Flagged FRA: a vessel bought abroad keeps its CFR (ESP…, GBR…)
    if not rows or not all(row["countryCode"] == "FRA" for row in rows):
        raise RuntimeError("Fleet register API: no French vessels, the filter may have changed")

    # The import of a day may predate the events registered later that day: count them
    changes = [row for row in rows if datetime.date.fromisoformat(row["eventStartDate"][:10]) >= imported_on]
    at_least = "" if len(changes) < len(rows) else "au moins "
    entries = [row for row in changes if row["eventTypeCode"] in FLEET_ENTRIES]
    exits = [row for row in changes if row["eventTypeCode"] in FLEET_EXITS]
    age = (today - imported_on).days
    print(f"  {at_least}{len(changes)} French vessels changed since the import of {imported_on} ({age} days): "
          f"{len(entries)} entries, {len(exits)} exits")
    if not changes or (
        len(entries) + len(exits) < FLEET_REGISTER_MIN_ENTRIES_AND_EXITS and age < FLEET_REGISTER_MAX_AGE_DAYS
    ):
        return []

    by_event: dict[str, int] = {}
    for row in changes:
        by_event[row["eventTypeCode"]] = by_event.get(row["eventTypeCode"], 0) + 1

    def line(row: dict) -> str:
        return f"- {row['eventStartDate'][:10]} `{row['eventTypeCode']}` {row['identificationCfr']} {row['vesselName']}"

    return [
        Finding(
            key=f"fleet-register:{imported_on}",
            title=f"Registre de la flotte : {at_least}{len(changes)} navires français modifiés depuis l'import du "
            f"{imported_on}",
            body="\n".join(
                [
                    f"La production montre le registre importé le {imported_on} (il y a {age} jours, "
                    f"{quality['registerVessels']} navires FRA). Depuis, d'après le "
                    f"[registre de la flotte de l'UE]({FLEET_REGISTER_SEARCH}) :",
                    "",
                    f"- {len(entries)} entrées dans la flotte ({', '.join(sorted(FLEET_ENTRIES))})",
                    f"- {len(exits)} sorties ({', '.join(sorted(FLEET_EXITS))})",
                    f"- {at_least}{len(changes)} navires avec un nouvel événement : "
                    + ", ".join(f"{count} {event}" for event, count in sorted(by_event.items(), key=lambda e: -e[1])),
                    "",
                    "<details><summary>Entrées et sorties</summary>",
                    "",
                    *[line(row) for row in entries + exits][:100],
                    "",
                    "</details>",
                    "",
                    "Pour mettre à jour :",
                    "",
                    "- [ ] Sur le registre, filtrer la France, puis Export Data → « Latest Event (All Data) » (CSV,"
                    " avec un CAPTCHA)",
                    "- [ ] L'importer dans `/admin` → « Importer des navires » ; vérifier que les colonnes sont"
                    " reconnues (alias de `VesselsCsvParser`)",
                    "- [ ] Relancer « Ports d'attache par les quartiers » (`FindHomePortsFromRegistration`) pour les"
                    " nouveaux navires",
                ]
            ),
        )
    ]


OAI = {"oai": "http://www.openarchives.org/OAI/2.0/", "dc": "http://purl.org/dc/elements/1.1/"}


def check_ifremer() -> list[Finding]:
    edition = int(metadata(IFREMER_CSV)["edition"])
    # Each Bilan is published in the spring of the year after its edition: harvest every record since then
    url = (
        f"{ARCHIMER_OAI}?verb=ListRecords&metadataPrefix=oai_dc&set=LANGUE:FR&from={edition + 1}-01-01"
    )
    findings = {}
    pages = 0
    while url:
        pages += 1
        if pages > 500:
            raise RuntimeError("Archimer: too many pages")
        root = ElementTree.fromstring(http_get(url))
        error = root.find("oai:error", OAI)
        if error is not None:
            if error.get("code") == "noRecordsMatch":
                break
            raise RuntimeError(f"Archimer: {error.get('code')} {error.text}")
        for record in root.iterfind(".//oai:record", OAI):
            for title in record.iterfind(".//dc:title", OAI):
                match = re.search(r"Bilan (\d{4}) du statut des ressources halieutiques", title.text or "")
                if match and int(match.group(1)) > edition:
                    links = [
                        identifier.text
                        for identifier in record.iterfind(".//dc:identifier", OAI)
                        if (identifier.text or "").startswith("http")
                    ]
                    year = int(match.group(1))
                    findings[year] = Finding(
                        key=f"ifremer:{year}",
                        title=f"Statut des stocks : Bilan Ifremer {year} publié",
                        body="\n".join(
                            [
                                f"**{title.text}**",
                                "",
                                *[f"- {link}" for link in links],
                                "",
                                "Pour mettre à jour `backend/src/main/resources/ifremer/stock-status.csv` :",
                                "",
                                "- [ ] Rendre les pages de l'Annexe 3 en PNG (`pdftoppm`) : ses tableaux sont des images",
                                "- [ ] Reprendre chaque stock, statut et tonnage par région, avec les noms FranceAgriMer",
                                "- [ ] Changer `# edition`, `# url` et l'en-tête",
                                "- [ ] `./gradlew :backend:test` (les TAC doivent toujours correspondre à des stocks)",
                            ]
                        ),
                    )
        token = root.find(".//oai:resumptionToken", OAI)
        url = (
            f"{ARCHIMER_OAI}?verb=ListRecords&resumptionToken={urllib.parse.quote(token.text)}"
            if token is not None and token.text
            else None
        )
    return list(findings.values())


def check_france_agrimer(today: datetime.date) -> list[Finding]:
    ports = json.loads(http_get(f"{PRODUCTION_URL}/v1/ports"))
    years = [port["auction"]["year"] for port in ports if isinstance(port.get("auction"), dict)]
    if not years:
        raise RuntimeError(f"No auction sales in {PRODUCTION_URL}/v1/ports")
    year = max(years) + 1
    # The workbook of a year is published in the next one (A25 in 2026-07), in the folder of its month. Look until
    # the end of the year after, in case it is late.
    for publication_year in (year + 1, year + 2):
        for month in range(1, 13):
            if datetime.date(publication_year, month, 1) > today:
                return []
            for extension in ("xlsm", "pdf"):
                url = (
                    f"{FRANCE_AGRIMER_FILES}/{publication_year}-{month:02d}/"
                    f"BIL-MER-VENTES_HAM-A{year % 100:02d}.{extension}"
                )
                if exists(url):
                    return [
                        Finding(
                            key=f"franceagrimer:{year}",
                            title=f"Ventes en criée : bilan FranceAgriMer {year} publié",
                            body="\n".join(
                                [
                                    f"La production montre les ventes de {year - 1} ; FranceAgriMer a publié {year} :",
                                    "",
                                    f"- {url}",
                                    "",
                                    "- [ ] Télécharger le classeur `.xlsm` (le PDF a les mêmes chiffres, mais ne"
                                    " s'importe pas)",
                                    "- [ ] L'importer dans `/admin` → « Ventes en criée »",
                                    "- [ ] Rattacher les criées restées sans port (`ImportAuctionSales.ALIASES`)",
                                ]
                            ),
                        )
                    ]
    return []


def check_france_agrimer_monthly() -> list[Finding]:
    quality = json.loads(http_get(f"{PRODUCTION_URL}/v1/ports/data-quality"))
    if "seasonsLastYear" not in quality:
        raise NotReady(f"No seasonsLastYear in {PRODUCTION_URL}/v1/ports/data-quality: deploy the backend first")
    shown = quality["seasonsLastYear"]

    # The dataset's JSON may hold raw control characters in its description
    dataset = json.loads(http_get(FRANCE_AGRIMER_MONTHLY_DATASET), strict=False)
    csv_url = next(
        (resource["url"] for resource in dataset.get("resources", []) if ".csv" in resource["url"].lower()), None
    )
    if not csv_url:
        raise RuntimeError(f"No CSV in {FRANCE_AGRIMER_MONTHLY_DATASET}")
    lines = http_get(csv_url, timeout=300).decode("latin-1").splitlines()
    header = [column.strip().lower() for column in lines[0].split(";")] if lines else []
    if "année" not in header or "mois" not in header:
        raise RuntimeError(f"Not the monthly series: {csv_url} starts with {lines[0][:100] if lines else 'nothing'}")
    year_index, month_index = header.index("année"), header.index("mois")
    months_by_year: dict[int, set[int]] = {}
    for line in lines[1:]:
        cells = line.split(";")
        if len(cells) > max(year_index, month_index) and cells[year_index].strip().isdigit():
            months_by_year.setdefault(int(cells[year_index]), set()).add(int(cells[month_index]))
    complete = [year for year, months in months_by_year.items() if len(months) == 12]
    if not complete:
        raise RuntimeError(f"No complete year in {csv_url}")
    last_year = max(complete)
    last_month = max(months_by_year[max(months_by_year)])
    print(f"  the series runs to {max(months_by_year)}-{last_month:02d}, complete to {last_year}; production shows "
          f"{shown or 'nothing'}")
    if shown is not None and last_year <= shown:
        return []

    file_name = re.search(r"[^/=]+\.csv", urllib.parse.unquote(csv_url), re.IGNORECASE)
    return [
        Finding(
            key=f"franceagrimer-monthly:{last_year}",
            title=f"Saisons des criées : série mensuelle FranceAgriMer complète jusqu'à {last_year}",
            body="\n".join(
                [
                    (f"La production montre les saisons jusqu'à {shown}" if shown else
                     "La production n'a encore aucune saison par criée")
                    + f" ; la série mensuelle de FranceAgriMer va maintenant jusqu'à {last_month:02d}/"
                    f"{max(months_by_year)}, avec {last_year} complète :",
                    "",
                    f"- {file_name.group(0) if file_name else 'CSV'} : {csv_url}",
                    "- Fiche : https://www.data.gouv.fr/datasets/serie-mensuelle-par-espece-produits-de-la-mer/",
                    "",
                    "- [ ] Télécharger le CSV tel quel",
                    "- [ ] L'importer dans `/admin` → « Saisons des criées » (après le classeur « Ventes en criée »)",
                    "- [ ] Rattacher les criées restées sans port (`ImportAuctionSales.ALIASES`), vérifier les espèces"
                    " sans saison à la criée (`AuctionSeasons.match`)",
                ]
            ),
        )
    ]


def open_issues(findings: list[Finding]) -> None:
    subprocess.run(
        ["gh", "label", "create", LABEL, "--color", "0e8a16", "--description", "A new edition of reference data",
         "--force"],
        check=True,
        capture_output=True,
    )
    listed = subprocess.run(
        ["gh", "issue", "list", "--label", LABEL, "--state", "all", "--limit", "1000", "--json", "body"],
        check=True,
        capture_output=True,
        text=True,
    )
    bodies = "\n".join(issue["body"] for issue in json.loads(listed.stdout))
    for finding in findings:
        marker = f"<!-- {LABEL}:{finding.key} -->"
        if marker in bodies:
            print(f"{finding.key}: issue already opened")
            continue
        subprocess.run(
            ["gh", "issue", "create", "--label", LABEL, "--title", finding.title, "--body",
             f"{finding.body}\n\n{marker}"],
            check=True,
        )


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__.split("\n\n")[0])
    parser.add_argument("--open-issues", action="store_true", help="open a GitHub issue for each new edition")
    arguments = parser.parse_args()

    today = datetime.date.today()
    checks = {
        "EU TACs": check_eu,
        "Ifremer": check_ifremer,
        "FranceAgriMer": lambda: check_france_agrimer(today),
        "FranceAgriMer monthly": check_france_agrimer_monthly,
        "EU fleet register": lambda: check_fleet_register(today),
    }
    findings = []
    failed = False
    for name, check in checks.items():
        try:
            found = check()
        except NotReady as error:
            # A pull request may change what production serves: only the scheduled and manual runs must have it
            print(f"::{'error' if arguments.open_issues else 'warning'}::{name}: {error}")
            failed = failed or arguments.open_issues
            continue
        except Exception as error:  # noqa: BLE001 - report every source, then fail
            print(f"::error::{name}: {error!r}")
            failed = True
            continue
        print(f"{name}: {len(found) or 'no'} new edition{'s' if len(found) != 1 else ''}")
        for finding in found:
            print(f"  {finding.key}: {finding.title}")
        findings += found

    if arguments.open_issues and findings:
        open_issues(findings)
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
