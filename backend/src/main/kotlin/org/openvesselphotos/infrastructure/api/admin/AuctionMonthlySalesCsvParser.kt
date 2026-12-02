package org.openvesselphotos.infrastructure.api.admin

import org.openvesselphotos.domain.entities.AuctionMonthlySales
import org.openvesselphotos.domain.exceptions.BackendUsageErrorCode
import org.openvesselphotos.domain.exceptions.BackendUsageException
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.CodingErrorAction

/**
 * Reads FranceAgriMer's VISIONet series "Série mensuelle par espèce" (SCR-MER-mensuel-Axx-yy.csv), as downloaded:
 * semicolon-separated, in Latin-1, with the columns Criée;Code FAO;Espèce;Année;Mois;Quantités;Montant, the quantities
 * in kg with a decimal comma. The names are padded with spaces. The rows of an auction or a species "Non diffusible"
 * (statistical secrecy) are left out.
 */
object AuctionMonthlySalesCsvParser {
    private const val NOT_DISCLOSED = "Non diffusible"
    private const val KG_PER_TONNE = 1000.0
    private const val BOM = "\uFEFF"
    private val COLUMNS =
        mapOf(
            "auction" to "criee",
            "species" to "espece",
            "year" to "annee",
            "month" to "mois",
            "quantity" to "quantites",
        )

    fun parse(content: ByteArray): List<AuctionMonthlySales> {
        val lines = decode(content).lines().filter { it.isNotBlank() }
        val header =
            lines
                .firstOrNull()
                ?.split(';')
                ?.map { normalize(it) }
                .orEmpty()
        val index =
            COLUMNS.mapValues { (_, name) ->
                header.indexOf(name).takeIf { it >= 0 }
                    ?: throw invalid(
                        "No column \"$name\": is it FranceAgriMer's VISIONet series \"Série mensuelle par espèce\"?",
                    )
            }

        return lines.drop(1).mapIndexedNotNull { lineIndex, line ->
            val cells = line.split(';').map { it.trim() }
            val cell = { column: String -> cells.getOrNull(index.getValue(column)).orEmpty() }
            val auction = cell("auction")
            val species = cell("species")
            if (auction.isEmpty() || species.isEmpty() || auction == NOT_DISCLOSED || species == NOT_DISCLOSED) {
                return@mapIndexedNotNull null
            }
            val year = cell("year").toIntOrNull()
            val month = cell("month").toIntOrNull()?.takeIf { it in 1..12 }
            val quantity =
                cell("quantity")
                    .replace(',', '.')
                    .replace(" ", "")
                    .ifEmpty { "0" }
                    .toDoubleOrNull()
            if (year == null || month == null || quantity == null) {
                throw invalid("Line ${lineIndex + 2}: invalid year, month or quantity.")
            }

            AuctionMonthlySales(auction, species, year, month, quantity / KG_PER_TONNE)
        }
    }

    /** UTF-8 when it is, Latin-1 as published otherwise */
    private fun decode(content: ByteArray): String =
        try {
            Charsets.UTF_8
                .newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(content))
                .toString()
                .removePrefix(BOM)
        } catch (_: CharacterCodingException) {
            String(content, Charsets.ISO_8859_1)
        }

    /** "Criée" → "criee" */
    private fun normalize(value: String): String =
        java.text.Normalizer
            .normalize(value.trim(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "")
            .lowercase()

    private fun invalid(message: String) = BackendUsageException(BackendUsageErrorCode.INVALID_INPUT, message)
}
