package org.openvesselphotos.infrastructure.web

import org.openvesselphotos.domain.entities.HomePortCoverage
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What the pages of the ports site share for search engines and AI assistants: questions answered in one sourced
 * sentence (FAQPage), the date of the data, and the sources (see PortsContentController.methodology).
 */
object PortsSeo {
    const val TAGLINE = "chiffres et données de la pêche professionnelle"
    const val FRANCE_AGRIMER = "FranceAgriMer, ventes déclarées en halles à marée"
    const val FRANCE_AGRIMER_URL = "https://www.franceagrimer.fr"

    /** FranceAgriMer's monthly sales of each species at each auction (VISIONet), the seasons of the auctions */
    const val FRANCE_AGRIMER_MONTHLY_URL =
        "https://www.data.gouv.fr/datasets/serie-mensuelle-par-espece-produits-de-la-mer/"
    const val IFREMER = "Ifremer, bilan du statut des ressources halieutiques débarquées"
    const val FLEET_REGISTER = "registre de la flotte de pêche de l’Union européenne"
    const val FLEET_REGISTER_URL = "https://vessel-register.oceans-and-fisheries.ec.europa.eu/search-vessel"
    const val GFW_URL = "https://globalfishingwatch.org"
    const val METHODOLOGY_PATH = "/methodologie"
    const val SPECIES_PATH = "/especes"
    const val PORTS_CSV_PATH = "/donnees/ports.csv"
    const val SALES_CSV_PATH = "/donnees/criees.csv"
    const val CHANGELOG_PATH = "/mises-a-jour"
    const val SMALL_SCALE_PATH = "/petite-peche-cotiere"
    const val LEGAL_PATH = "/mentions-legales"
    const val SHARE_IMAGES_PATH = "/images/partage"

    fun portPath(slug: String) = "/ports/$slug"

    fun speciesPath(slug: String) = "$SPECIES_PATH/$slug"

    /** The image of a page when shared, see ShareImagesController */
    fun homeImage(baseUrl: String) = "$baseUrl$SHARE_IMAGES_PATH/accueil.png"

    fun portImage(
        baseUrl: String,
        slug: String,
    ) = "$baseUrl$SHARE_IMAGES_PATH/ports/$slug.png"

    fun speciesImage(
        baseUrl: String,
        slug: String,
    ) = "$baseUrl$SHARE_IMAGES_PATH/especes/$slug.png"

    data class Question(
        val question: String,
        /** One sentence, with its figure, its source and its year */
        val answer: String,
    )

    /** e.g. "20 novembre 2026" */
    fun date(day: LocalDate): String = day.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRANCE))

    fun faqSection(questions: List<Question>): String =
        if (questions.isEmpty()) {
            ""
        } else {
            "<section><h2>Questions fréquentes</h2>" +
                questions.joinToString("") { "<h3>${escapeHtml(it.question)}</h3><p>${escapeHtml(it.answer)}</p>" } +
                "</section>"
        }

    fun faqStructuredData(questions: List<Question>): List<Map<String, Any?>> =
        if (questions.isEmpty()) {
            emptyList()
        } else {
            listOf(
                mapOf(
                    "@context" to "https://schema.org",
                    "@type" to "FAQPage",
                    "mainEntity" to
                        questions.map {
                            mapOf(
                                "@type" to "Question",
                                "name" to it.question,
                                "acceptedAnswer" to mapOf("@type" to "Answer", "text" to it.answer),
                            )
                        },
                ),
            )
        }

    /** "Mis à jour le…": search engines and AI assistants favour pages that say how fresh their figures are */
    fun updatedOn(day: LocalDate?): String =
        day?.let {
            """<p>Mis à jour le <time datetime="$it">${date(it)}</time> · """ +
                """<a href="$CHANGELOG_PATH">historique des mises à jour</a></p>"""
        } ?: ""

    /**
     * e.g. "5 400 des 6 012 navires français du registre de la flotte de pêche de l’Union européenne ont un port
     * d’attache : 4 320 d’après leurs retours au port relevés par nos bénévoles, 73 d’après leurs positions à quai…"
     */
    fun coverageSentence(coverage: HomePortCoverage): String? {
        if (coverage.registerVessels == 0) return null
        val number = PortsPagesController::number
        val vessels = "navires français du $FLEET_REGISTER"
        val withHomePort =
            if (coverage.withHomePort >= coverage.registerVessels) {
                "Les ${number(coverage.registerVessels)} $vessels ont tous un port d’attache"
            } else {
                val total = number(coverage.registerVessels)
                "${number(coverage.withHomePort)} des $total $vessels ont un port d’attache"
            }
        val sources =
            listOfNotNull(
                coverage.fromPortReturns.takeIf { it > 0 }?.let {
                    "${number(it)} d’après leurs retours au port relevés par nos bénévoles"
                },
                "${number(coverage.fromObservations)} d’après leurs positions à quai",
                "${number(coverage.fromPortVisits)} d’après leurs escales relevées par Global Fishing Watch",
                coverage.fromRegistration.takeIf { it > 0 }?.let {
                    "${number(it)} d’après leur quartier d’immatriculation"
                },
            )

        return "$withHomePort : " + sources.dropLast(1).joinToString(", ") + " et " + sources.last() + "."
    }

    /** e.g. "92 %", with a no-break space */
    fun percent(share: Double): String = "${Math.round(share * 100)} %"

    fun breadcrumb(
        baseUrl: String,
        vararg items: Pair<String, String>,
    ): Map<String, Any?> =
        mapOf(
            "@context" to "https://schema.org",
            "@type" to "BreadcrumbList",
            "itemListElement" to
                (listOf(Site.PORTS.siteName to "/") + items).mapIndexed { index, (name, path) ->
                    mapOf("@type" to "ListItem", "position" to index + 1, "name" to name, "item" to baseUrl + path)
                },
        )

    fun nav(vararg items: Pair<String, String?>): String =
        """<nav><a href="/">${Site.PORTS.siteName}</a>""" +
            items.joinToString("") { (name, path) ->
                " › " + (path?.let { """<a href="$it">${escapeHtml(name)}</a>""" } ?: escapeHtml(name))
            } + "</nav>"

    /** The figures of the site as a dataset, with its CSV downloads: Google Dataset Search indexes them */
    fun dataset(
        baseUrl: String,
        updatedOn: LocalDate?,
        auctionYear: Int?,
    ): Map<String, Any?> =
        mapOf(
            "@context" to "https://schema.org",
            "@type" to "Dataset",
            "name" to "La pêche professionnelle en France : flotte par port et ventes des criées",
            "description" to
                "Les navires de pêche professionnelle français par port d’attache, par engin de pêche et par taille " +
                "($FLEET_REGISTER, positions des navires), et les ventes de chaque criée par espèce : tonnages, " +
                "valeurs et prix moyens ($FRANCE_AGRIMER).",
            "url" to baseUrl + METHODOLOGY_PATH,
            "inLanguage" to "fr",
            "isAccessibleForFree" to true,
            "keywords" to
                listOf(
                    "pêche professionnelle",
                    "flotte de pêche française",
                    "ports de pêche",
                    "criées",
                    "débarquements",
                    "prix du poisson",
                ),
            "creator" to mapOf("@type" to "Organization", "name" to Site.PORTS.siteName, "url" to "$baseUrl/"),
            "spatialCoverage" to mapOf("@type" to "Place", "name" to "France"),
            "temporalCoverage" to auctionYear?.let { "${it - 1}/$it" },
            "dateModified" to updatedOn?.toString(),
            "isBasedOn" to listOf(FRANCE_AGRIMER_URL, FRANCE_AGRIMER_MONTHLY_URL, FLEET_REGISTER_URL, GFW_URL),
            "distribution" to
                listOf(
                    mapOf(
                        "@type" to "DataDownload",
                        "name" to "Les ports de pêche et leur flotte",
                        "encodingFormat" to "text/csv",
                        "contentUrl" to baseUrl + PORTS_CSV_PATH,
                    ),
                    mapOf(
                        "@type" to "DataDownload",
                        "name" to "Les ventes des criées par espèce",
                        "encodingFormat" to "text/csv",
                        "contentUrl" to baseUrl + SALES_CSV_PATH,
                    ),
                ),
        ).filterValues { it != null }
}
