package org.openvesselphotos.domain.entities

/** Sales declared at a fish auction (halle à marée, criée) in a year, for a species or for all species. */
data class AuctionSpeciesSales(
    /** e.g. Boulogne */
    val auction: String,
    val year: Int,
    /** null for all species */
    val species: String?,
    val quantityTonnes: Double,
    val valueThousandEuros: Double,
    /** The port of the auction (LOCODE), when matched; only read by AuctionSalesRepository.findSpeciesSales */
    val portLocode: String? = null,
) {
    /** Average price, in € per kg */
    val priceEurosPerKg: Double? get() = if (quantityTonnes > 0) valueThousandEuros / quantityTonnes else null
}

/** Sales of a species in all French auctions in a month (1 to 12) */
data class SpeciesMonthlySales(
    val species: String,
    val year: Int,
    val month: Int,
    val quantityTonnes: Double,
)

/**
 * Sales of a species at a fish auction in a month (1 to 12), from FranceAgriMer's VISIONet monthly series: the species
 * is named as in the series (e.g. "BAR COMMUN OU EUROPEEN"), more finely than in the yearly workbook
 */
data class AuctionMonthlySales(
    val auction: String,
    val species: String,
    val year: Int,
    val month: Int,
    val quantityTonnes: Double,
)

/** Where the season of a species comes from */
enum class SeasonScope {
    /** Its sales at the auction of the port */
    AUCTION,

    /** Its sales in all French auctions, when it sells too little at the auction for a season of its own */
    FRANCE,
}

/** The season of a species: its sales by month, from January */
data class Season(
    /** 12 quantities, in tonnes: an average year at the auction, or the last year in France */
    val monthlyQuantitiesTonnes: List<Double>,
    val scope: SeasonScope,
)

/** The content of FranceAgriMer's yearly workbook "Ventes déclarées en halles à marée" */
data class AuctionSalesData(
    val sales: List<AuctionSpeciesSales>,
    val monthlySales: List<SpeciesMonthlySales>,
)

/** The auction of a port, with its sales of the last two years and the seasons of its species */
data class PortAuction(
    val name: String,
    val year: Int,
    val sales: List<AuctionSpeciesSales>,
    /** The season of each species, by name as sold, when known: at the auction, or else in France */
    val seasons: Map<String, Season>,
    /** The years the seasons at the auction are averaged over, e.g. 2020..2024; null when none is */
    val seasonYears: IntRange? = null,
    /** The stocks each species is landed from in the waters of the port, by name as sold, when Ifremer assesses them */
    val stocks: Map<String, SpeciesStocks> = emptyMap(),
    /** Ifremer's assessment, to credit it */
    val stockAssessment: StockAssessment = StockAssessment.NONE,
    /** The TACs each species is fished under in the waters of the port, by name as sold, when the Union fixes them */
    val quotas: Map<String, SpeciesQuotas> = emptyMap(),
    /** The Council regulation, to credit it */
    val fishingOpportunities: FishingOpportunities = FishingOpportunities.NONE,
)

/** The sales of all species at the auction of a port, in its last year */
data class AuctionTotal(
    val portLocode: String,
    val auction: String,
    val year: Int,
    val quantityTonnes: Double,
    val valueThousandEuros: Double,
)

/** A species sold in the French auctions in its last year, compared with the year before (FranceAgriMer) */
data class SpeciesSales(
    /** e.g. Sole commune */
    val name: String,
    /** In the URL of its page, e.g. "sole-commune" */
    val slug: String,
    val year: Int,
    val quantityTonnes: Double,
    val valueThousandEuros: Double,
    val previousQuantityTonnes: Double?,
    val previousValueThousandEuros: Double?,
    /** Its sales at each auction in [year], the largest first */
    val auctions: List<AuctionSpeciesSales>,
    /** Its sales in all French auctions by month of [year], when known */
    val monthlySales: List<SpeciesMonthlySales>,
    /** The stocks it is landed from, when Ifremer assesses them */
    val stocks: SpeciesStocks? = null,
    /** The TACs it is fished under, with France's quotas, when the Union fixes them */
    val quotas: SpeciesQuotas? = null,
) {
    val priceEurosPerKg: Double? get() = if (quantityTonnes > 0) valueThousandEuros / quantityTonnes else null
}
