package org.openvesselphotos.domain.use_cases.admin

import org.openvesselphotos.config.UseCase
import org.openvesselphotos.domain.entities.AuctionMonthlySales
import org.openvesselphotos.domain.entities.DataSource
import org.openvesselphotos.domain.entities.DataUpdate
import org.openvesselphotos.domain.exceptions.BackendUsageErrorCode
import org.openvesselphotos.domain.exceptions.BackendUsageException
import org.openvesselphotos.domain.repositories.AuctionSalesRepository
import org.openvesselphotos.domain.repositories.DataUpdateRepository
import org.openvesselphotos.domain.repositories.PortRepository
import org.springframework.transaction.annotation.Transactional
import java.time.LocalDate

data class AuctionMonthlySalesImportResult(
    /** The first and the last month of the series, e.g. "2020-01" and "2025-06" */
    val from: String,
    val to: String,
    val auctions: Int,
    /** Auction to port, e.g. "St Malo → Saint-Malo (FRSML)" */
    val matched: List<String>,
    /** Auctions whose port is not known: their sales are kept, but not shown */
    val unmatched: List<String>,
    val species: Int,
)

/**
 * Replaces the monthly sales of the fish auctions, their seasons, with FranceAgriMer's VISIONet series. Each auction is
 * matched to a port as by [ImportAuctionSales], its abbreviations spelled out (e.g. "St Malo" as "Saint Malo").
 */
@UseCase
class ImportAuctionMonthlySales(
    private val auctionSalesRepository: AuctionSalesRepository,
    private val portRepository: PortRepository,
    private val dataUpdateRepository: DataUpdateRepository,
) {
    @Transactional
    fun execute(sales: List<AuctionMonthlySales>): AuctionMonthlySalesImportResult {
        if (sales.isEmpty()) {
            throw BackendUsageException(
                BackendUsageErrorCode.INVALID_INPUT,
                "No monthly auction sales found in the file.",
            )
        }
        val ports = portRepository.findAllWithVessels().map { it.port }
        val auctions = sales.map { it.auction }.distinct().sorted()
        val portByAuction =
            auctions
                .mapNotNull { auction ->
                    ImportAuctionSales.matchPort(spellOut(auction), ports)?.let { auction to it }
                }.toMap()
        auctionSalesRepository.replaceAllMonthly(sales, portByAuction.mapValues { it.value.locode })
        val first = sales.minWith(compareBy({ it.year }, { it.month }))
        val last = sales.maxWith(compareBy({ it.year }, { it.month }))
        dataUpdateRepository.add(
            DataUpdate(
                DataSource.AUCTION_MONTHLY_SALES,
                LocalDate.now(),
                "Ventes mensuelles de ${portByAuction.size} criées, de ${monthName(first.month)} ${first.year} " +
                    "à ${monthName(last.month)} ${last.year}",
            ),
        )

        return AuctionMonthlySalesImportResult(
            from = "%d-%02d".format(first.year, first.month),
            to = "%d-%02d".format(last.year, last.month),
            auctions = auctions.size,
            matched = portByAuction.map { (auction, port) -> "$auction → ${port.name} (${port.locode})" },
            unmatched = auctions.filter { it !in portByAuction },
            species = sales.map { it.species }.distinct().size,
        )
    }

    companion object {
        private val MONTHS =
            listOf(
                "janvier",
                "février",
                "mars",
                "avril",
                "mai",
                "juin",
                "juillet",
                "août",
                "septembre",
                "octobre",
                "novembre",
                "décembre",
            )

        fun monthName(month: Int): String = MONTHS[month - 1]

        /** "St Gilles Croix de Vie" → "Saint Gilles Croix de Vie" */
        fun spellOut(auction: String): String = auction.replace(Regex("\\bSt\\b\\.?", RegexOption.IGNORE_CASE), "Saint")
    }
}
