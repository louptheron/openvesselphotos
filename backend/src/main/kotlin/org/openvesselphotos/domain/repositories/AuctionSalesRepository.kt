package org.openvesselphotos.domain.repositories

import org.openvesselphotos.domain.entities.AuctionMonthlySales
import org.openvesselphotos.domain.entities.AuctionSpeciesSales
import org.openvesselphotos.domain.entities.AuctionTotal
import org.openvesselphotos.domain.entities.SpeciesMonthlySales

interface AuctionSalesRepository {
    /** Replaces every sale with the given ones; [portByAuction] gives the port (LOCODE) of each auction, when matched */
    fun replaceAll(
        sales: List<AuctionSpeciesSales>,
        monthlySales: List<SpeciesMonthlySales>,
        portByAuction: Map<String, String>,
    )

    /** The sales of the auction of the port, all years */
    fun findByPort(locode: String): List<AuctionSpeciesSales>

    /** The sales of each species (not the totals) at every auction, all years, with the port of the auction */
    fun findSpeciesSales(): List<AuctionSpeciesSales>

    /** Monthly sales of all the species of the year */
    fun findMonthlySales(year: Int): List<SpeciesMonthlySales>

    /** The total sales of each auction matched to a port, in its last year */
    fun findTotals(): List<AuctionTotal>

    /**
     * Replaces every monthly sale of the auctions with the given ones; [portByAuction] gives the port (LOCODE) of each
     * auction, when matched
     */
    fun replaceAllMonthly(
        sales: List<AuctionMonthlySales>,
        portByAuction: Map<String, String>,
    )

    /** The years of the monthly sales in which every month is known, in order */
    fun findCompleteMonthlyYears(): List<Int>

    /** The monthly sales of the auction of the port, all years */
    fun findMonthlyByPort(locode: String): List<AuctionMonthlySales>
}
