package org.openvesselphotos.domain.entities

import java.text.Normalizer

/**
 * The seasons of the species sold at an auction: its own monthly sales (FranceAgriMer's VISIONet series), averaged over
 * its complete years; or the monthly sales in all French auctions (the yearly workbook), for the species it sells too
 * little of for a season of its own.
 *
 * The two sources do not name the species the same way: the series names each species of the sales slips ("BAR COMMUN
 * OU EUROPEEN", "PIEUVRES, POULPES NCA (GROUPE)"), the workbook groups them ("Bar", "Pieuvre, poulpe"). A species of the
 * series belongs to the species of the workbook that its name starts with, word by word, e.g. "Merlu" for "MERLU
 * COMMUN", "Baudroies" for "BAUDROIE ROUSSE": the longest one when several do, e.g. "Chinchard à queue jaune" rather
 * than "Chinchard". The species named after another but distinct from it ([DISTINCT_SPECIES]) only belong to a species
 * of the workbook named as they are.
 */
object AuctionSeasons {
    /** Below this average sold in a year, in tonnes, the monthly sales at the auction are too few to make a season */
    const val MIN_YEARLY_TONNES = 10.0

    /** The fewest complete years for a season at the auction */
    private const val MIN_YEARS = 2

    /**
     * Species of the series named after another species but distinct from it, by their normalized words: the sole of
     * the workbook is the common sole, its whiting is not the blue whiting (poutassou)
     */
    private val DISTINCT_SPECIES =
        setOf("merlan bleu", "plie cynoglosse", "sole du senegal", "sole perdrix", "sole pole")

    /** Other names of species of the workbook, as named in the series, by their normalized words */
    private val SERIES_NAMES = mapOf("crevette bouquet" to "bouquet")

    /** "dit", "dite", "dît" (e.g. "GRISET DÎT DORADE GRISE"): the name that follows is another name of the species */
    private val ALSO_NAMED = Regex("\\s+d[iî]te?\\s+", RegexOption.IGNORE_CASE)

    private val SEPARATORS = Regex("[,()]")

    /** The years of the sales in which every month is known: an average year is made of them */
    fun completeYears(sales: List<AuctionMonthlySales>): List<Int> =
        sales
            .groupBy { it.year }
            .filterValues { yearSales -> yearSales.map { it.month }.toSet().size == 12 }
            .keys
            .sorted()

    /** The years the seasons at the auction are averaged over, e.g. 2020..2024; null when too few are complete */
    fun averagedYears(sales: List<AuctionMonthlySales>): IntRange? =
        completeYears(sales).takeIf { it.size >= MIN_YEARS }?.let { it.first()..it.last() }

    /**
     * The season of each species sold at the auction, by its name in the workbook: at the auction when it sells enough
     * there, else in France when known
     *
     * @param species The species sold at the auction, as named in the workbook
     * @param auctionSales The monthly sales of the auction (VISIONet), all years
     * @param franceSales The monthly sales in all French auctions of each species (the workbook), by name as sold
     */
    fun of(
        species: List<String>,
        auctionSales: List<AuctionMonthlySales>,
        franceSales: Map<String, List<SpeciesMonthlySales>>,
    ): Map<String, Season> {
        val workbookNames = auctionSales.map { it.species }.distinct().associateWith { match(it, species) }
        val auctionSeasons =
            averagedYears(auctionSales)
                ?.let { years ->
                    auctionSales
                        .filter { it.year in years }
                        .groupBy { workbookNames[it.species] }
                        .mapValues { (_, sales) -> auctionSeason(sales, years.count()) }
                }.orEmpty()

        return species
            .mapNotNull { name ->
                val season = auctionSeasons[name] ?: franceSales[name]?.let { franceSeason(it) }
                season?.let { name to it }
            }.toMap()
    }

    /** The average year of the sales, when enough is sold for a season */
    private fun auctionSeason(
        sales: List<AuctionMonthlySales>,
        yearCount: Int,
    ): Season? {
        val tonnesByMonth =
            sales.groupBy { it.month }.mapValues { (_, monthSales) ->
                monthSales.sumOf { it.quantityTonnes }
            }
        val monthly = (1..12).map { (tonnesByMonth[it] ?: 0.0) / yearCount }

        return Season(monthly, SeasonScope.AUCTION).takeIf { monthly.sum() >= MIN_YEARLY_TONNES }
    }

    /** The season in France, when every month is known */
    private fun franceSeason(sales: List<SpeciesMonthlySales>): Season? =
        sales
            .takeIf { it.size == 12 }
            ?.sortedBy { it.month }
            ?.let { Season(it.map { month -> month.quantityTonnes }, SeasonScope.FRANCE) }

    /** The species of the workbook a species of the series belongs to, among [species]; null when none */
    fun match(
        seriesName: String,
        species: List<String>,
    ): String? {
        val seriesNames = alternatives(seriesName)
        val isDistinct = seriesNames.any { it.joinToString(" ") in DISTINCT_SPECIES }

        return species
            .mapNotNull { name ->
                alternatives(name)
                    .filter { words -> seriesNames.any { if (isDistinct) it == words else it.startsWith(words) } }
                    .maxOfOrNull { it.size }
                    ?.let { name to it }
            }.maxByOrNull { it.second }
            ?.first
    }

    /** The names of a species, each as its words, e.g. "Buccin (bulot)" → [[buccin], [bulot]] */
    private fun alternatives(name: String): List<List<String>> {
        val names =
            (
                listOf(name.replace(ALSO_NAMED, " ")) + name.split(ALSO_NAMED, 0).takeIf { it.size > 1 }.orEmpty() +
                    name.split(SEPARATORS)
            ).map { words(it) }
                .filter { it.isNotEmpty() }
        val otherNames = names.mapNotNull { SERIES_NAMES[it.joinToString(" ")]?.let { other -> words(other) } }

        return (names + otherNames).distinct()
    }

    /** "Rouget-Barbet de roche" → [rouget, barbet, de, roche]: no accents, singular, "st" as "saint" */
    private fun words(name: String): List<String> =
        Normalizer
            .normalize(name, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .lowercase()
            .split(Regex("[^a-z]+"))
            .filter { it.isNotEmpty() }
            .map { word ->
                when {
                    word == "st" -> "saint"
                    word.length > 3 && word.endsWith("s") -> word.dropLast(1)
                    else -> word
                }
            }

    private fun List<String>.startsWith(prefix: List<String>) = size >= prefix.size && subList(0, prefix.size) == prefix
}
