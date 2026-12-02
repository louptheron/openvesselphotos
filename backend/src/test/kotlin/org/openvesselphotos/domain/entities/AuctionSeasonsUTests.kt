package org.openvesselphotos.domain.entities

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class AuctionSeasonsUTests {
    private val workbookSpecies =
        listOf(
            "Bar",
            "Baudroies",
            "Sole",
            "Merlan",
            "Dorade grise",
            "Buccin (bulot)",
            "Pieuvre, poulpe",
            "Raie lisse (blonde)",
            "Coquille Saint-Jacques",
            "Crevette bouquet",
            "Chinchard",
            "Chinchard à queue jaune",
        )

    @Test
    fun `match Should find the species of the workbook a species of the series belongs to`() {
        mapOf(
            "BAR COMMUN OU EUROPEEN" to "Bar",
            "BAR TACHETE" to "Bar",
            "BAUDROIE ROUSSE" to "Baudroies",
            "BAUDROIES" to "Baudroies",
            "SOLE COMMUNE" to "Sole",
            "GRISET DÎT DORADE GRISE" to "Dorade grise",
            "BUCCIN DIT BULOT" to "Buccin (bulot)",
            "PIEUVRES, POULPES NCA (GROUPE)" to "Pieuvre, poulpe",
            "RAIE LISSE DÎTE BLONDE" to "Raie lisse (blonde)",
            "COQUILLE ST JACQUES" to "Coquille Saint-Jacques",
            "BOUQUET" to "Crevette bouquet",
            "CHINCHARD COMMUN" to "Chinchard",
            "CHINCHARD A QUEUE JAUNE" to "Chinchard à queue jaune",
        ).forEach { (seriesName, species) ->
            assertThat(AuctionSeasons.match(seriesName, workbookSpecies)).`as`(seriesName).isEqualTo(species)
        }
    }

    @Test
    fun `match Should not put a species in another one it is only named after`() {
        // "BARBUE" starts with "Bar" but not with its word
        listOf("BARBUE", "SOLE-PERDRIX", "SOLE DU SENEGAL", "MERLAN BLEU DÎT POUTASSOU", "ROUSSETTES").forEach {
            assertThat(AuctionSeasons.match(it, workbookSpecies)).`as`(it).isNull()
        }
        assertThat(AuctionSeasons.match("SOLE-POLE", listOf("Sole", "Sole-pole"))).isEqualTo("Sole-pole")
    }

    @Test
    fun `of Should average the complete years of the auction, else use the season in France`() {
        val auctionSales =
            listOf(2023, 2024).flatMap { year ->
                (1..12).flatMap { month ->
                    listOf(
                        AuctionMonthlySales(
                            "Erquy",
                            "BAR COMMUN OU EUROPEEN",
                            year,
                            month,
                            if (month ==
                                1
                            ) {
                                10.0 * (year - 2022)
                            } else {
                                1.0
                            },
                        ),
                        AuctionMonthlySales("Erquy", "BAR TACHETE", year, month, 0.5),
                        // Too little to make a season
                        AuctionMonthlySales("Erquy", "SOLE COMMUNE", year, month, 0.1),
                    )
                }
            } +
                // An incomplete year, left out
                AuctionMonthlySales("Erquy", "BAR COMMUN OU EUROPEEN", 2025, 1, 1000.0)
        val franceSole = (1..12).map { SpeciesMonthlySales("Sole", 2025, it, it.toDouble()) }

        val seasons = AuctionSeasons.of(listOf("Bar", "Sole", "Congre"), auctionSales, mapOf("Sole" to franceSole))

        assertThat(AuctionSeasons.completeYears(auctionSales)).containsExactly(2023, 2024)
        val bar = seasons.getValue("Bar")
        assertThat(bar.scope).isEqualTo(SeasonScope.AUCTION)
        assertThat(bar.monthlyQuantitiesTonnes.first()).isEqualTo(15.5)
        assertThat(bar.monthlyQuantitiesTonnes.drop(1)).allMatch { it == 1.5 }
        assertThat(seasons.getValue("Sole").scope).isEqualTo(SeasonScope.FRANCE)
        assertThat(seasons.getValue("Sole").monthlyQuantitiesTonnes.last()).isEqualTo(12.0)
        assertThat(seasons).doesNotContainKey("Congre")
    }

    @Test
    fun `of Should use the season in France with a single complete year at the auction`() {
        val auctionSales = (1..12).map { AuctionMonthlySales("Erquy", "BAR COMMUN OU EUROPEEN", 2024, it, 100.0) }
        val franceBar = (1..12).map { SpeciesMonthlySales("Bar", 2025, it, 1.0) }

        val seasons = AuctionSeasons.of(listOf("Bar"), auctionSales, mapOf("Bar" to franceBar))

        assertThat(seasons.getValue("Bar").scope).isEqualTo(SeasonScope.FRANCE)
    }
}
