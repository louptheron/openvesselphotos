package org.openvesselphotos.infrastructure.api.outputs

import org.openvesselphotos.domain.entities.AuctionTotal
import org.openvesselphotos.domain.entities.FishingOpportunities
import org.openvesselphotos.domain.entities.Port
import org.openvesselphotos.domain.entities.PortAuction
import org.openvesselphotos.domain.entities.PortDetails
import org.openvesselphotos.domain.entities.PortVessel
import org.openvesselphotos.domain.entities.PortWithVesselCount
import org.openvesselphotos.domain.entities.SpeciesQuotas
import org.openvesselphotos.domain.entities.SpeciesStocks
import org.openvesselphotos.domain.entities.StockAssessment
import org.openvesselphotos.infrastructure.web.PagesController

data class PortDataOutput(
    val locode: String,
    val name: String,
    val country: String,
    /** WGS 84; null until the port's position is imported */
    val latitude: Double?,
    val longitude: Double?,
    val vesselCount: Int,
    /** Vessels by main gear (FAO code, e.g. OTB for bottom otter trawls), for those whose gear is known */
    val gearCounts: Map<String, Int>,
    /** The fish auction of the port, when it has one: its sales of all species in its last year */
    val auction: AuctionTotalDataOutput?,
    /** In the URL of its page on the ports site, e.g. "le-guilvinec" for /ports/le-guilvinec; null in a port's details */
    val slug: String? = null,
) {
    companion object {
        fun from(portWithVesselCount: PortWithVesselCount) =
            from(
                portWithVesselCount.port,
                portWithVesselCount.vesselCount,
                portWithVesselCount.vesselCountByGear,
                portWithVesselCount.auction,
            ).copy(slug = portWithVesselCount.slug)

        fun from(
            port: Port,
            vesselCount: Int,
            gearCounts: Map<String, Int> = emptyMap(),
            auction: AuctionTotal? = null,
        ) = PortDataOutput(
            locode = port.locode,
            name = port.name,
            country = port.country,
            latitude = port.latitude,
            longitude = port.longitude,
            vesselCount = vesselCount,
            gearCounts = gearCounts,
            auction =
                auction?.let {
                    AuctionTotalDataOutput(it.auction, it.year, it.quantityTonnes, it.valueThousandEuros)
                },
        )
    }
}

data class AuctionTotalDataOutput(
    val name: String,
    val year: Int,
    val quantityTonnes: Double,
    val valueThousandEuros: Double,
)

data class PortVesselDataOutput(
    val cfr: String,
    val name: String?,
    val registration: String?,
    /** FAO code (ISSCFV), from the EU fleet register */
    val vesselType: String?,
    val lengthMeters: Double?,
    val yearBuilt: Int?,
    /** Gross tonnage */
    val tonnageGt: Double?,
    /** FAO code (ISSCFG) */
    val mainGear: String?,
    val observationsTotal: Int,
    val observationsAtPort: Int,
    val meanDistanceKm: Double?,
    /** IMPORT: from the imported observations; GFW: the port it visited most in a year, on Global Fishing Watch */
    val homePortSource: String,
    /** The vessel's page on Open Vessel Photos, when it has one */
    val pageUrl: String?,
    val photoCount: Int,
    val mainPhoto: PhotoDataOutput?,
    /** The company owning the vessel, from a public source */
    val owner: VesselOwnerDataOutput?,
) {
    companion object {
        /** [baseUrl]: the base URL of Open Vessel Photos, which serves the vessel pages and photos */
        fun from(
            baseUrl: String,
            portVessel: PortVessel,
        ): PortVesselDataOutput {
            val homePort = portVessel.homePort
            val vessel = portVessel.vessel?.vessel
            val photos = portVessel.vessel?.photos.orEmpty()

            return PortVesselDataOutput(
                cfr = homePort.cfr,
                name = vessel?.name ?: homePort.vesselName,
                registration = vessel?.registration,
                vesselType = vessel?.register?.vesselType,
                lengthMeters = vessel?.register?.lengthMeters,
                yearBuilt = vessel?.register?.yearBuilt,
                tonnageGt = vessel?.register?.tonnageGt,
                mainGear = vessel?.register?.mainGear,
                observationsTotal = homePort.observationsTotal,
                observationsAtPort = homePort.observationsAtPort,
                meanDistanceKm = homePort.meanDistanceKm,
                homePortSource = homePort.source.name,
                pageUrl = vessel?.let { baseUrl + PagesController.vesselPath(it) },
                photoCount = photos.size,
                mainPhoto = photos.firstOrNull()?.let { PhotoDataOutput.from(baseUrl, vessel!!, it) },
                owner = portVessel.owner?.let { VesselOwnerDataOutput(it.name, it.group, it.sourceUrl) },
            )
        }
    }
}

data class VesselOwnerDataOutput(
    val name: String,
    val group: String?,
    val sourceUrl: String,
)

data class PortDetailsDataOutput(
    val port: PortDataOutput,
    val vessels: List<PortVesselDataOutput>,
    val auction: AuctionDataOutput?,
) {
    companion object {
        fun from(
            baseUrl: String,
            details: PortDetails,
        ) = PortDetailsDataOutput(
            port = PortDataOutput.from(details.port, details.vessels.size),
            vessels = details.vessels.map { PortVesselDataOutput.from(baseUrl, it) },
            auction = details.auction?.let { AuctionDataOutput.from(it) },
        )
    }
}

/** Sales declared at the fish auction of a port in its last year, compared with the year before (FranceAgriMer) */
data class AuctionDataOutput(
    /** e.g. Boulogne */
    val name: String,
    val year: Int,
    val quantityTonnes: Double,
    val valueThousandEuros: Double,
    val priceEurosPerKg: Double?,
    /** Quantity sold the year before, when known */
    val previousQuantityTonnes: Double?,
    /** The main species sold, by value */
    val species: List<AuctionSpeciesDataOutput>,
    /** The years the seasons at the auction are averaged over; null when no species has one */
    val seasonYears: SeasonYearsOutput?,
    /** Ifremer's assessment, the source of the stock statuses of the species; null when none has one */
    val stockAssessment: StockAssessmentOutput?,
    /** The Council regulation, the source of the TACs of the species; null when none has one */
    val fishingOpportunities: FishingOpportunitiesOutput?,
) {
    companion object {
        private const val MAX_SPECIES = 12

        fun from(auction: PortAuction): AuctionDataOutput? {
            val sales = auction.sales.filter { it.year == auction.year }
            val previousSales = auction.sales.filter { it.year == auction.year - 1 }.associateBy { it.species }
            val total = sales.find { it.species == null } ?: return null

            return AuctionDataOutput(
                name = auction.name,
                year = auction.year,
                quantityTonnes = total.quantityTonnes,
                valueThousandEuros = total.valueThousandEuros,
                priceEurosPerKg = total.priceEurosPerKg,
                previousQuantityTonnes = previousSales[null]?.quantityTonnes,
                species =
                    sales
                        .filter { it.species != null && it.quantityTonnes > 0 && !it.species.startsWith("Autres") }
                        .sortedByDescending { it.valueThousandEuros }
                        .take(MAX_SPECIES)
                        .map { sale ->
                            AuctionSpeciesDataOutput(
                                name = sale.species!!,
                                quantityTonnes = sale.quantityTonnes,
                                valueThousandEuros = sale.valueThousandEuros,
                                priceEurosPerKg = sale.priceEurosPerKg,
                                previousQuantityTonnes = previousSales[sale.species]?.quantityTonnes,
                                monthlyQuantitiesTonnes = auction.seasons[sale.species]?.monthlyQuantitiesTonnes,
                                seasonScope = auction.seasons[sale.species]?.scope?.name,
                                stockStatus = auction.stocks[sale.species]?.let { StockStatusOutput.from(it) },
                                quotas = auction.quotas[sale.species]?.let { FishingOpportunityOutput.from(it) },
                            )
                        },
                seasonYears = auction.seasonYears?.let { SeasonYearsOutput(it.first, it.last) },
                stockAssessment =
                    auction.stockAssessment
                        .takeIf { auction.stocks.isNotEmpty() }
                        ?.let { StockAssessmentOutput.from(it) },
                fishingOpportunities =
                    auction.fishingOpportunities
                        .takeIf { auction.quotas.isNotEmpty() }
                        ?.let { FishingOpportunitiesOutput.from(it) },
            )
        }
    }
}

/** e.g. from 2020 to 2024 */
data class SeasonYearsOutput(
    val from: Int,
    val to: Int,
)

data class AuctionSpeciesDataOutput(
    val name: String,
    val quantityTonnes: Double,
    val valueThousandEuros: Double,
    val priceEurosPerKg: Double?,
    val previousQuantityTonnes: Double?,
    /**
     * Its sales by month, from January: its season, at the auction (an average year of [AuctionDataOutput.seasonYears])
     * or in France (the last year) as [seasonScope] says; null when not known
     */
    val monthlyQuantitiesTonnes: List<Double>?,
    /** A SeasonScope: AUCTION or FRANCE; null without season */
    val seasonScope: String?,
    /** The status of the stocks it is landed from in the waters of the port (Ifremer); null when not assessed */
    val stockStatus: StockStatusOutput?,
    /** The TACs it is fished under in the waters of the port, France's largest quota first; null when it has none */
    val quotas: List<FishingOpportunityOutput>?,
)

data class StockStatusOutput(
    /** A StockStatus (e.g. BON_ETAT), or VARIABLE when the main stocks differ */
    val status: String,
    /** e.g. "en bon état", "variable selon le stock" */
    val label: String,
    val stocks: List<FishStockOutput>,
) {
    companion object {
        const val VARIABLE = "VARIABLE"

        fun from(stocks: SpeciesStocks): StockStatusOutput =
            StockStatusOutput(
                status = stocks.status?.name ?: VARIABLE,
                label = stocks.status?.label ?: "variable selon le stock",
                stocks =
                    stocks.stocks.map {
                        FishStockOutput(it.name, it.region.label, it.status.name, it.status.label, it.tonnes)
                    },
            )
    }
}

data class FishStockOutput(
    /** As Ifremer names it, e.g. "Sole commune (Solea solea), Division VIId" */
    val name: String,
    val region: String,
    val status: String,
    val label: String,
    /** French landings from the stock in the region */
    val tonnes: Double,
)

data class StockAssessmentOutput(
    /** e.g. 2025 for the "Bilan 2025", of the landings of 2024 */
    val edition: Int,
    val url: String,
) {
    companion object {
        fun from(assessment: StockAssessment) = StockAssessmentOutput(assessment.edition, assessment.url)
    }
}

data class FishingOpportunityOutput(
    /** e.g. "SOL/07D." */
    val tacCode: String,
    /** e.g. "Manche Est (7d)" */
    val area: String,
    /** null when the Union does not set it */
    val tacTonnes: Double?,
    /** The initial quota of France, before exchanges */
    val franceTonnes: Double,
) {
    companion object {
        fun from(quotas: SpeciesQuotas): List<FishingOpportunityOutput> =
            quotas.quotas.map { FishingOpportunityOutput(it.tacCode, it.area, it.tacTonnes, it.franceTonnes) }
    }
}

data class FishingOpportunitiesOutput(
    /** The year of the TACs, e.g. 2026 */
    val year: Int,
    val url: String,
) {
    companion object {
        fun from(opportunities: FishingOpportunities) =
            FishingOpportunitiesOutput(opportunities.year, opportunities.url)
    }
}
