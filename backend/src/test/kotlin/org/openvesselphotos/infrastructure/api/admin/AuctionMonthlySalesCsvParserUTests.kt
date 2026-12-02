package org.openvesselphotos.infrastructure.api.admin

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.openvesselphotos.domain.entities.AuctionMonthlySales
import org.openvesselphotos.domain.exceptions.BackendUsageException

class AuctionMonthlySalesCsvParserUTests {
    @Test
    fun `parse Should read the series as published, in Latin-1, in tonnes, without the undisclosed rows`() {
        val csv =
            """
            Criée;Code FAO;Espèce;Année;Mois;Quantités;Montant
            Agde                  ;BSS;BAR COMMUN OU EUROPEEN          ;2020;1;2375,34;31340,57
            St Malo               ;SCE;COQUILLE ST JACQUES             ;2024;12;1 500,5;9000,00
            Non diffusible        ;HKE;MERLU COMMUN                    ;2020;1;12,00;40,00
            Agde                  ;XXX;Non diffusible                  ;2020;1;12,00;40,00
            """.trimIndent()

        val sales = AuctionMonthlySalesCsvParser.parse(csv.toByteArray(Charsets.ISO_8859_1))

        assertThat(sales).containsExactly(
            AuctionMonthlySales("Agde", "BAR COMMUN OU EUROPEEN", 2020, 1, 2.37534),
            AuctionMonthlySales("St Malo", "COQUILLE ST JACQUES", 2024, 12, 1.5005),
        )
        // Saved again in UTF-8
        assertThat(AuctionMonthlySalesCsvParser.parse(csv.toByteArray(Charsets.UTF_8))).hasSize(2)
    }

    @Test
    fun `parse Should reject other files`() {
        assertThatThrownBy { AuctionMonthlySalesCsvParser.parse("cfr;name\nFRA1;X".toByteArray()) }
            .isInstanceOf(BackendUsageException::class.java)
        assertThatThrownBy {
            AuctionMonthlySalesCsvParser.parse("Criée;Espèce;Année;Mois;Quantités\nAgde;BAR;2020;13;1".toByteArray())
        }.isInstanceOf(BackendUsageException::class.java)
    }
}
