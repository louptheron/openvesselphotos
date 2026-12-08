package org.openvesselphotos.infrastructure.api

import jakarta.servlet.http.Cookie
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.Test
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito.`when`
import org.openvesselphotos.TestImages
import org.openvesselphotos.TestWorkbooks
import org.openvesselphotos.config.AdminAuthentication
import org.openvesselphotos.domain.entities.Vessel
import org.openvesselphotos.domain.entities.WikidataData
import org.openvesselphotos.domain.fishing_activity.FishingActivityRepository
import org.openvesselphotos.domain.fishing_activity.FishingCell
import org.openvesselphotos.domain.fishing_activity.FishingEvent
import org.openvesselphotos.domain.fishing_activity.PortVisit
import org.openvesselphotos.domain.images.ImageDownloader
import org.openvesselphotos.domain.use_cases.public_api.RecordUsage
import org.openvesselphotos.domain.wikidata.WikidataClient
import org.openvesselphotos.infrastructure.web.IndexNowNotifier
import org.openvesselphotos.infrastructure.web.Site
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.http.MediaType
import org.springframework.mock.web.MockMultipartFile
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.header
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.test.web.servlet.setup.MockMvcBuilders
import org.springframework.web.context.WebApplicationContext
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import java.time.Instant

@SpringBootTest(
    properties = [
        "openvesselphotos.admin-password=test-password",
        // Never Global Fishing Watch, whatever the environment
        "openvesselphotos.gfw-token=",
        // Every vessel without photo described by the register is released
        "openvesselphotos.vessels-without-photos.since=2000-01-01",
    ],
)
@AutoConfigureMockMvc
@Testcontainers
class PublicAndAdminApiITests {
    companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer("postgres:17-alpine")

        @DynamicPropertySource
        @JvmStatic
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("openvesselphotos.database.url") {
                "postgres://${postgres.username}:${postgres.password}@${postgres.host}:${postgres.firstMappedPort}/${postgres.databaseName}"
            }
        }
    }

    @Autowired
    lateinit var mockMvc: MockMvc

    @Autowired
    lateinit var webApplicationContext: WebApplicationContext

    /** Imports would download from Wikimedia Commons */
    @MockitoBean
    lateinit var imageDownloader: ImageDownloader

    /** The Wikidata import would query the Wikidata Query Service */
    @MockitoBean
    lateinit var wikidataClient: WikidataClient

    /** Disabled without key: records the vessels it is told of */
    @MockitoSpyBean
    lateinit var indexNowNotifier: IndexNowNotifier

    @Autowired
    lateinit var recordUsage: RecordUsage

    @Autowired
    lateinit var fishingActivityRepository: FishingActivityRepository

    private fun adminCookie(): Cookie {
        val response =
            mockMvc
                .perform(
                    post(
                        "/v1/admin/login",
                    ).contentType(MediaType.APPLICATION_JSON).content("""{"password":"test-password"}"""),
                ).andExpect(status().isNoContent)
                .andReturn()
                .response

        return requireNotNull(response.getCookie(AdminAuthentication.COOKIE_NAME))
    }

    private fun submitPhoto(
        keyType: String,
        key: String,
        vesselName: String? = null,
    ) {
        val request =
            multipart("/v1/$keyType/$key/photos")
                .header("Sec-Fetch-Site", "same-origin")
                .file(MockMultipartFile("file", "boat.jpg", "image/jpeg", TestImages.create(1200, 800)))
                .param("credit", "J. Le Bihan")
                .param("licence", "CC-BY-4.0")
                .param("takenOn", "2026-06-01")
        vesselName?.let { request.param("vesselName", it) }

        mockMvc.perform(request).andExpect(status().isCreated).andExpect(jsonPath("$.status").value("PENDING"))
    }

    @Test
    fun `A submitted photo Should be public under both keys once approved and linked`() {
        submitPhoto("cfr", "FRA000123456", "Ker Avel")

        // Not public before review
        mockMvc.perform(get("/v1/cfr/FRA000123456")).andExpect(status().isNotFound)

        // The admin approves it
        mockMvc.perform(get("/v1/admin/queue")).andExpect(status().isUnauthorized)
        val cookie = adminCookie()
        val queue =
            mockMvc
                .perform(get("/v1/admin/queue").cookie(cookie))
                .andExpect(status().isOk)
                .andExpect(
                    jsonPath(
                        "$.photos[?(@.photo.submittedKey == 'FRA000123456')].vessel",
                    ).value(org.hamcrest.Matchers.contains(null as Any?)),
                ).andReturn()
                .response.contentAsString
        val photoId =
            Regex(
                """"id":(\d+),"number":null,"submittedKeyType":"cfr","submittedKey":"FRA000123456"""",
            ).find(queue)!!.groupValues[1]
        mockMvc.perform(get("/v1/admin/photos/$photoId.jpg").cookie(cookie)).andExpect(status().isOk)
        mockMvc.perform(post("/v1/admin/photos/$photoId/approve").cookie(cookie)).andExpect(status().isNoContent)

        mockMvc
            .perform(get("/v1/cfr/FRA000123456"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value("Ker Avel"))
            .andExpect(jsonPath("$.flag").value("FRA"))
            .andExpect(jsonPath("$.photos[0].n").value(1))
            .andExpect(jsonPath("$.photos[0].licence").value("CC-BY-4.0"))
            .andExpect(jsonPath("$.photos[0].takenOn").value("2026-06-01"))
            .andExpect(jsonPath("$.photos[0].urls.cfr").value("http://localhost/v1/cfr/FRA000123456/photos/1.jpg"))
            .andExpect(jsonPath("$.photos[0].urls.mmsi").doesNotExist())
        mockMvc
            .perform(get("/v1/cfr/FRA000123456.jpg").param("size", "320"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.IMAGE_JPEG))

        // Someone suggests the MMSI; once approved, the same photo is served under it
        mockMvc
            .perform(
                post("/v1/cfr/FRA000123456/link")
                    .header("Sec-Fetch-Site", "same-origin")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"keyType":"mmsi","key":"227000101","contributor":"A. Morvan"}"""),
            ).andExpect(status().isCreated)
        val linkId =
            Regex(""""keyLinks":\[\{"id":(\d+)""")
                .find(
                    mockMvc
                        .perform(get("/v1/admin/queue").cookie(cookie))
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/links/$linkId/approve").cookie(cookie)).andExpect(status().isNoContent)

        mockMvc.perform(get("/v1/mmsi/227000101/photos/1.jpg")).andExpect(status().isOk)
        // History events carry their type and details, for clients to translate them
        mockMvc
            .perform(get("/v1/mmsi/227000101"))
            .andExpect(
                jsonPath(
                    "$.history[?(@.type == 'KEY_LINKED')].key",
                ).value(org.hamcrest.Matchers.contains("MMSI 227000101")),
            ).andExpect(
                jsonPath(
                    "$.history[?(@.type == 'KEY_LINKED')].linkedTo",
                ).value(org.hamcrest.Matchers.contains("CFR FRA000123456")),
            ).andExpect(
                jsonPath(
                    "$.history[?(@.type == 'PHOTO_PUBLISHED')].photoNumber",
                ).value(org.hamcrest.Matchers.contains(1)),
            )
        mockMvc
            .perform(get("/v1/search").param("q", "ker"))
            .andExpect(jsonPath("$[0].mmsi").value("227000101"))
            .andExpect(jsonPath("$[0].mainPhoto.urls.mmsi").value("http://localhost/v1/mmsi/227000101/photos/1.jpg"))
        mockMvc.perform(get("/v1/vessels/recent")).andExpect(jsonPath("$[0].cfr").value("FRA000123456"))

        // A report removes the photo
        mockMvc
            .perform(
                post("/v1/mmsi/227000101/photos/1/reports")
                    .header("Sec-Fetch-Site", "same-origin")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"reason":"WRONG_VESSEL"}"""),
            ).andExpect(status().isCreated)
        val reportId =
            Regex(""""reports":\[\{"id":(\d+)""")
                .find(
                    mockMvc
                        .perform(get("/v1/admin/queue").cookie(cookie))
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/reports/$reportId/remove-photo").cookie(cookie)).andExpect(status().isNoContent)
        mockMvc.perform(get("/v1/cfr/FRA000123456/photos/1.jpg")).andExpect(status().isNotFound)
    }

    @Test
    fun `An anonymous photo Should be credited to an Open Vessel Photos contributor`() {
        mockMvc
            .perform(
                multipart("/v1/mmsi/227000444/photos")
                    .header("Sec-Fetch-Site", "same-origin")
                    .file(MockMultipartFile("file", "boat.jpg", "image/jpeg", TestImages.create(800, 600)))
                    .param("credit", "  ")
                    .param("licence", "CC-BY-4.0"),
            ).andExpect(status().isCreated)
        val cookie = adminCookie()
        val photoId =
            Regex(""""id":(\d+),"number":null,"submittedKeyType":"mmsi","submittedKey":"227000444"""")
                .find(
                    mockMvc
                        .perform(get("/v1/admin/queue").cookie(cookie))
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/photos/$photoId/approve").cookie(cookie)).andExpect(status().isNoContent)

        mockMvc
            .perform(get("/v1/mmsi/227000444"))
            .andExpect(jsonPath("$.photos[0].credit").value("Contributeur openvesselphotos"))
            .andExpect(jsonPath("$.photos[0].attribution").value("Photo: Contributeur openvesselphotos, CC BY 4.0"))
    }

    @Test
    fun `Invalid requests Should return explicit errors`() {
        mockMvc
            .perform(
                get("/v1/mmsi/12"),
            ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("INVALID_KEY"))
        mockMvc.perform(get("/v1/mmsi/999999999")).andExpect(status().isNotFound)
        mockMvc
            .perform(
                multipart("/v1/mmsi/227000555/photos")
                    .header("Sec-Fetch-Site", "same-origin")
                    .file(MockMultipartFile("file", "x.jpg", "image/jpeg", "nope".toByteArray()))
                    .param("credit", "Me")
                    .param("licence", "CC0-1.0"),
            ).andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.code").value("INVALID_IMAGE"))
        mockMvc
            .perform(
                post("/v1/admin/login").contentType(MediaType.APPLICATION_JSON).content("""{"password":"wrong"}"""),
            ).andExpect(status().isUnauthorized)
    }

    @Test
    fun `Pages Should be rendered for search engines`() {
        // A vessel whose name tries to inject HTML and a script
        submitPhoto("cfr", "FRA000999888", "</script><b>Evil</b>")
        val cookie = adminCookie()
        val queue =
            mockMvc
                .perform(get("/v1/admin/queue").cookie(cookie))
                .andReturn()
                .response.contentAsString
        val photoId =
            Regex(
                """"id":(\d+),"number":null,"submittedKeyType":"cfr","submittedKey":"FRA000999888"""",
            ).find(queue)!!.groupValues[1]
        mockMvc.perform(post("/v1/admin/photos/$photoId/approve").cookie(cookie)).andExpect(status().isNoContent)
        // Another French vessel: related to the first one
        submitPhoto("cfr", "FRA000999777", "SISTER SHIP")
        val sisterPhotoId =
            Regex(
                """"id":(\d+),"number":null,"submittedKeyType":"cfr","submittedKey":"FRA000999777"""",
            ).find(
                mockMvc
                    .perform(get("/v1/admin/queue").cookie(cookie))
                    .andReturn()
                    .response.contentAsString,
            )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/photos/$sisterPhotoId/approve").cookie(cookie)).andExpect(status().isNoContent)

        val html =
            mockMvc
                .perform(get("/vessels/cfr/FRA000999888"))
                .andExpect(status().isOk)
                .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
                .andReturn()
                .response.contentAsString
        assertThat(html)
            .contains(
                "<title>&lt;/script&gt;&lt;b&gt;Evil&lt;/b&gt; (CFR FRA000999888) — 1 photo | Open Vessel Photos</title>",
            ).contains("""<link rel="canonical" href="http://localhost/vessels/cfr/FRA000999888" />""")
            .contains(""""@type":"ImageObject"""")
            .contains(""""license":"https://creativecommons.org/licenses/by/4.0/"""")
            .contains(""""acquireLicensePage":"http://localhost/docs#licences"""")
            .contains(""""encodingFormat":"image/jpeg"""")
            .containsPattern(""""copyrightNotice":"© [^"]+"""")
            .contains(""""uploadDate":"""")
            .contains("\\u003c/script>\\u003cb>Evil")
            .contains("<h1>&lt;/script&gt;&lt;b&gt;Evil&lt;/b&gt;</h1>")
            .doesNotContain("<b>Evil</b>")
            .doesNotContain("noindex")
            .contains("""<meta name="robots" content="max-image-preview:large" />""")
            .containsPattern(
                """<figure><a href="http://localhost/v1/cfr/FRA000999888/photos/1/[a-z0-9-]+\.jpg\?size=full"><img """,
            )

        // Each page has a French version under /fr, which search engines find from the hreflang links
        assertThat(html)
            .contains("""<html lang="en">""")
            .contains("""<link rel="alternate" hreflang="fr" href="http://localhost/fr/vessels/cfr/FRA000999888" />""")
            .contains(
                """<link rel="alternate" hreflang="x-default" href="http://localhost/vessels/cfr/FRA000999888" />""",
            )
            // The vessel's name in its photos' URLs
            .contains("""src="http://localhost/v1/cfr/FRA000999888/photos/1/script-b-evil-b.jpg?size=""")
        val frenchHtml =
            mockMvc
                .perform(get("/fr/vessels/cfr/FRA000999888"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString
        assertThat(frenchHtml)
            .contains("""<html lang="fr">""")
            .contains("""<link rel="canonical" href="http://localhost/fr/vessels/cfr/FRA000999888" />""")
            .contains("""<link rel="alternate" hreflang="en" href="http://localhost/vessels/cfr/FRA000999888" />""")
            .contains("1 photo du navire &lt;/script&gt;&lt;b&gt;Evil&lt;/b&gt;")
            .contains("""<a href="/fr/vessels">Tous les navires</a>""")
            .contains("""<a href="/fr/vessels/cfr/FRA000999777">SISTER SHIP</a>""")
            .doesNotContain("noindex")
        assertThat(
            mockMvc
                .perform(get("/fr"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString,
        ).contains("<h1>La photothèque libre des navires, par CFR ou MMSI.</h1>")
            .contains("""<link rel="canonical" href="http://localhost/fr" />""")
        mockMvc.perform(get("/fr/vessels")).andExpect(status().isOk)
        mockMvc.perform(get("/fr/docs")).andExpect(status().isOk)
        mockMvc.perform(get("/fr/unknown-page")).andExpect(status().isNotFound)
        mockMvc
            .perform(get("/v1/cfr/FRA000999888/photos/1/script-b-evil-b.jpg"))
            .andExpect(status().isOk)
            .andExpect(content().contentType(MediaType.IMAGE_JPEG))
        mockMvc.perform(get("/v1/cfr/FRA000999888/photos/1/Not_A_Slug.jpg")).andExpect(status().isNotFound)

        mockMvc.perform(get("/vessels/cfr/FRA000000001")).andExpect(status().isNotFound)
        mockMvc.perform(get("/vessels/mmsi/nope")).andExpect(status().isNotFound)
        mockMvc.perform(get("/unknown-page")).andExpect(status().isNotFound)
        assertThat(
            mockMvc
                .perform(get("/").param("q", "ker"))
                .andReturn()
                .response.contentAsString,
        ).contains("noindex")
        assertThat(
            mockMvc
                .perform(get("/"))
                .andReturn()
                .response.contentAsString,
        ).contains("""<a href="/vessels/cfr/FRA000999888">""")
            .doesNotContain("noindex")
        mockMvc.perform(get("/docs")).andExpect(status().isOk)
        mockMvc
            .perform(get("/fr/legal"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<h1>Mentions légales</h1>")))
        assertThat(html)
            .contains("""rel="nofollow">Add a photo</a>""")
            .contains("""<a href="/vessels">All vessels</a>""")
            .contains("""<h2>Other vessels</h2><ul><li><a href="/vessels/cfr/FRA000999777">SISTER SHIP</a>""")
        mockMvc
            .perform(get("/v1/cfr/FRA000999888"))
            .andExpect(jsonPath("$.related[?(@.cfr == 'FRA000999777')].name").value("SISTER SHIP"))
            .andExpect(jsonPath("$.related[?(@.cfr == 'FRA000999888')]").doesNotExist())

        // The vessel directory links to every vessel page with photos
        assertThat(
            mockMvc
                .perform(get("/vessels"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString,
        ).contains("""<link rel="canonical" href="http://localhost/vessels" />""")
            .contains("""<li><a href="/vessels/cfr/FRA000999888">&lt;/script&gt;&lt;b&gt;Evil&lt;/b&gt;</a> """)
            .contains(""""@type":"CollectionPage"""")
            .doesNotContain("noindex")
        mockMvc
            .perform(get("/vessels").param("page", "1"))
            .andExpect(status().isMovedPermanently)
            .andExpect(header().string("Location", "/vessels"))
        mockMvc.perform(get("/vessels").param("page", "999")).andExpect(status().isNotFound)
        mockMvc.perform(get("/vessels").param("page", "nope")).andExpect(status().isNotFound)
        mockMvc
            .perform(get("/v1/vessels"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.page").value(1))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000999888')]").exists())

        // Filters: the flag comes from the CFR, or from the MMSI's MID (257: Norway) for vessels without CFR
        submitPhoto("mmsi", "257123450", "NORDLYS")
        val norwegianPhotoId =
            Regex(
                """"id":(\d+),"number":null,"submittedKeyType":"mmsi","submittedKey":"257123450"""",
            ).find(
                mockMvc
                    .perform(get("/v1/admin/queue").cookie(cookie))
                    .andReturn()
                    .response.contentAsString,
            )!!
                .groupValues[1]
        mockMvc
            .perform(
                post("/v1/admin/photos/$norwegianPhotoId/approve").cookie(cookie),
            ).andExpect(status().isNoContent)
        mockMvc
            .perform(get("/v1/vessels").param("flag", "nor"))
            .andExpect(jsonPath("$.vessels[?(@.mmsi == '257123450')]").exists())
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000999888')]").doesNotExist())
        mockMvc
            .perform(get("/v1/vessels").param("flag", "FRA"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000999888')]").exists())
            .andExpect(jsonPath("$.vessels[?(@.mmsi == '257123450')]").doesNotExist())
        mockMvc
            .perform(get("/v1/vessels").param("mainGear", "OTB"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000999888')]").doesNotExist())
        mockMvc
            .perform(get("/v1/vessels/filters"))
            .andExpect(jsonPath("$.flags[?(@.value == 'NOR')].countryCode").value("NO"))
            .andExpect(jsonPath("$.flags[?(@.value == 'FRA')].countryCode").value("FR"))
        // Filtered pages are not indexed, and keep their filters from page to page
        assertThat(
            mockMvc
                .perform(get("/vessels").param("flag", "NOR"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString,
        ).contains("<h1>Vessels with photos: flag Norway</h1>")
            .contains("""<li><a href="/vessels/mmsi/257123450">NORDLYS</a>""")
            .contains("noindex")
            .doesNotContain("""rel="canonical"""")
            .doesNotContain("FRA000999888")
        mockMvc
            .perform(get("/vessels").param("flag", "NOR").param("page", "1"))
            .andExpect(status().isMovedPermanently)
            .andExpect(header().string("Location", "/vessels?flag=NOR"))
        mockMvc
            .perform(get("/sitemap-pages.xml"))
            .andExpect(content().string(containsString("<loc>http://localhost/vessels</loc>")))
            .andExpect(content().string(containsString("<loc>http://localhost/fr</loc>")))

        mockMvc
            .perform(get("/sitemap.xml"))
            .andExpect(status().isOk)
            .andExpect(
                content().string(
                    containsString("<loc>http://localhost/sitemap-vessels-1.xml</loc>"),
                ),
            )
        mockMvc
            .perform(get("/sitemap-vessels-1.xml"))
            .andExpect(status().isOk)
            .andExpect(
                content().string(
                    containsString("<loc>http://localhost/vessels/cfr/FRA000999888</loc>"),
                ),
            ).andExpect(
                content().string(
                    containsString(
                        "<image:loc>http://localhost/v1/cfr/FRA000999888/photos/1/script-b-evil-b.jpg?size=full</image:loc>",
                    ),
                ),
            ).andExpect(
                content().string(
                    containsString(
                        "<loc>http://localhost/fr/vessels/cfr/FRA000999888</loc>",
                    ),
                ),
            ).andExpect(
                content().string(
                    containsString(
                        """<xhtml:link rel="alternate" hreflang="fr" href="http://localhost/fr/vessels/cfr/FRA000999888"/>""",
                    ),
                ),
            )
        mockMvc
            .perform(get("/robots.txt"))
            .andExpect(content().string(containsString("Sitemap: http://localhost/sitemap.xml")))
        // AI crawlers have a group of their own, which repeats the disallowed paths
        val robots =
            mockMvc
                .perform(get("/robots.txt"))
                .andReturn()
                .response.contentAsString
        val (allCrawlers, aiCrawlers) = robots.split("\n\n")
        assertThat(allCrawlers).startsWith("User-agent: *\nAllow: /\nDisallow: /admin\n")
        assertThat(aiCrawlers)
            .contains("User-agent: OAI-SearchBot\n", "User-agent: Claude-SearchBot\n", "User-agent: PerplexityBot\n")
            .contains("Allow: /\nDisallow: /admin\n")

        val llms =
            mockMvc
                .perform(get("/llms.txt"))
                .andExpect(status().isOk)
                .andExpect(content().contentTypeCompatibleWith("text/markdown"))
                .andReturn()
                .response.contentAsString
        assertThat(llms)
            .startsWith("# Open Vessel Photos\n\n> ")
            .contains("[Vessel directory](http://localhost/vessels)")
            .contains("[Latest photos](http://localhost/feed.xml)")
    }

    @Test
    fun `POST requests from outside the website Should need an active API key`() {
        fun upload(
            apiKey: String?,
            vararg params: Pair<String, String>,
            mmsi: String = "227000777",
        ) = mockMvc.perform(
            multipart("/v1/mmsi/$mmsi/photos")
                .file(MockMultipartFile("file", "boat.jpg", "image/jpeg", TestImages.create(800, 600)))
                .apply {
                    (mapOf("credit" to "Script", "licence" to "CC0-1.0") + params).forEach { (name, value) ->
                        param(name, value)
                    }
                }.apply { apiKey?.let { header("x-api-key", it) } },
        )

        upload(
            null,
        ).andExpect(
            status().isUnauthorized,
        ).andExpect(jsonPath("$.message").value(containsString("/api-key")))
        upload("ovp_wrong").andExpect(status().isUnauthorized)

        // Request a key (open to everyone), then the admin approves it
        mockMvc
            .perform(
                post("/v1/api-key-requests")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(
                        """{"name":"Fleet app","email":"dev@example.org","intendedUse":"Show vessel photos in our app"}""",
                    ),
            ).andExpect(status().isCreated)
        mockMvc
            .perform(
                post(
                    "/v1/api-key-requests",
                ).contentType(
                    MediaType.APPLICATION_JSON,
                ).content("""{"name":"x","email":"nope","intendedUse":"short"}"""),
            ).andExpect(status().isBadRequest)
        val cookie = adminCookie()
        val queue =
            mockMvc
                .perform(get("/v1/admin/queue").cookie(cookie))
                .andReturn()
                .response.contentAsString
        val requestId = Regex(""""apiKeyRequests":\[\{"id":(\d+)""").find(queue)!!.groupValues[1]
        val approval =
            mockMvc
                .perform(post("/v1/admin/api-keys/$requestId/approve").cookie(cookie))
                .andExpect(status().isOk)
                .andExpect(jsonPath("$.apiKey.status").value("ACTIVE"))
                .andReturn()
                .response.contentAsString
        val key = Regex(""""key":"(ovp_[A-Za-z0-9_-]+)"""").find(approval)!!.groupValues[1]
        val appId = Regex(""""publicId":"(app_[A-Za-z0-9_-]{12})"""").find(approval)!!.groupValues[1]

        upload(key).andExpect(status().isCreated)
        mockMvc
            .perform(get("/v1/admin/queue").cookie(cookie))
            .andExpect(jsonPath("$.photos[?(@.photo.submittedKey == '227000777')].apiKeyName").value("Fleet app"))
        mockMvc
            .perform(get("/v1/admin/api-keys").cookie(cookie))
            .andExpect(jsonPath("$[0].name").value("Fleet app"))
            .andExpect(jsonPath("$[0].lastUsedAt").isNotEmpty)

        // A photo taken on duty by a State agent: Licence Ouverte 2.0, and a pseudonymous id of the agent
        val contributorId = "a".repeat(64)
        val id =
            Regex("\"id\":(\\d+)")
                .find(
                    upload(
                        key,
                        "credit" to "DGAMPA",
                        "licence" to "etalab-2.0",
                        "contributorId" to contributorId,
                        mmsi = "227000666",
                    ).andExpect(status().isCreated)
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc
            .perform(get("/v1/admin/queue").cookie(cookie))
            .andExpect(jsonPath("$.photos[?(@.photo.id == $id)].photo.contributorId").value(contributorId))
            .andExpect(jsonPath("$.photos[?(@.photo.id == $id)].photo.licenceName").value("Licence Ouverte 2.0"))
        // Sent: the application can tell the agent it was received, before any review
        mockMvc
            .perform(get("/v1/submissions").param("contributorId", contributorId).header("x-api-key", key))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(id.toInt()))
            .andExpect(jsonPath("$[0].status").value("PENDING"))
            .andExpect(jsonPath("$[0].submittedAt").isNotEmpty)
            .andExpect(jsonPath("$[0].reviewedAt").isEmpty)
            .andExpect(jsonPath("$[0].urls").isEmpty)
        mockMvc.perform(post("/v1/admin/photos/$id/approve").cookie(cookie)).andExpect(status().isNoContent)
        mockMvc
            .perform(get("/v1/mmsi/227000666"))
            .andExpect(content().string(org.hamcrest.Matchers.not(containsString(contributorId))))
            .andExpect(
                jsonPath(
                    "$.photos[?(@.licence == 'etalab-2.0')].attribution",
                ).value("Photo: DGAMPA / Open Vessel Photos, Licence Ouverte 2.0"),
            )
        upload(key, "contributorId" to "agent@example.org").andExpect(status().isBadRequest)
        upload(key, "contributorId" to "a".repeat(65)).andExpect(status().isBadRequest)
        // Not from the website, which has no API key
        mockMvc
            .perform(
                multipart("/v1/mmsi/227000666/photos")
                    .header("Sec-Fetch-Site", "same-origin")
                    .file(MockMultipartFile("file", "boat.jpg", "image/jpeg", TestImages.create(800, 600)))
                    .param("credit", "Someone")
                    .param("licence", "CC0-1.0")
                    .param("contributorId", contributorId),
            ).andExpect(status().isBadRequest)

        // The application shows the agent the review of their photo, once
        mockMvc.perform(get("/v1/submissions").param("contributorId", contributorId)).andExpect(status().isUnauthorized)
        mockMvc
            .perform(get("/v1/submissions").param("contributorId", contributorId).header("x-api-key", key))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(id.toInt()))
            .andExpect(jsonPath("$[0].status").value("APPROVED"))
            .andExpect(jsonPath("$[0].mmsi").value("227000666"))
            .andExpect(jsonPath("$[0].urls.mmsi").value("http://localhost/v1/mmsi/227000666/photos/1.jpg"))
        mockMvc
            .perform(get("/v1/submissions").param("contributorId", "b".repeat(64)).header("x-api-key", key))
            .andExpect(jsonPath("$.length()").value(0))
        mockMvc.perform(post("/v1/submissions/$id/seen")).andExpect(status().isUnauthorized)
        mockMvc.perform(post("/v1/submissions/$id/seen").header("x-api-key", key)).andExpect(status().isNoContent)
        mockMvc.perform(post("/v1/submissions/$id/seen").header("x-api-key", key)).andExpect(status().isNoContent)
        mockMvc
            .perform(get("/v1/submissions").param("contributorId", contributorId).header("x-api-key", key))
            .andExpect(jsonPath("$.length()").value(0))
        // Not before review, and not for another key's photos
        val pendingId =
            Regex("\"id\":(\\d+)")
                .find(
                    upload(key, "contributorId" to contributorId, mmsi = "227000666")
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc
            .perform(post("/v1/submissions/$pendingId/seen").header("x-api-key", key))
            .andExpect(status().isConflict)
        // Still returned, until it is reviewed
        mockMvc
            .perform(get("/v1/submissions").param("contributorId", contributorId).header("x-api-key", key))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(pendingId.toInt()))
            .andExpect(jsonPath("$[0].status").value("PENDING"))
        mockMvc.perform(post("/v1/submissions/999999/seen").header("x-api-key", key)).andExpect(status().isNotFound)

        // From the website, through the application's link to the contribute page (?app=&contributorId=)
        fun uploadFromWebsite(vararg params: Pair<String, String>) =
            mockMvc.perform(
                multipart("/v1/mmsi/227000666/photos")
                    .header("Sec-Fetch-Site", "same-origin")
                    .file(MockMultipartFile("file", "boat.jpg", "image/jpeg", TestImages.create(800, 600)))
                    .param("credit", "Someone")
                    .param("licence", "CC0-1.0")
                    .apply { params.forEach { (name, value) -> param(name, value) } },
            )
        val webContributorId = "w".repeat(64)
        val webId =
            Regex("\"id\":(\\d+)")
                .find(
                    uploadFromWebsite("app" to appId, "contributorId" to webContributorId)
                        .andExpect(status().isCreated)
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc
            .perform(get("/v1/admin/queue").cookie(cookie))
            .andExpect(jsonPath("$.photos[?(@.photo.id == $webId)].apiKeyName").value("Fleet app"))
        mockMvc.perform(post("/v1/admin/photos/$webId/approve").cookie(cookie)).andExpect(status().isNoContent)
        mockMvc
            .perform(get("/v1/submissions").param("contributorId", webContributorId).header("x-api-key", key))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(webId.toInt()))
            .andExpect(jsonPath("$[0].status").value("APPROVED"))
        uploadFromWebsite("app" to "app_unknown00000", "contributorId" to webContributorId)
            .andExpect(status().isBadRequest)
        upload(key, "app" to "app_unknown00000").andExpect(status().isBadRequest)
        upload(key, "app" to appId).andExpect(status().isCreated)
        mockMvc
            .perform(get("/v1/admin/api-keys").cookie(cookie))
            .andExpect(jsonPath("$[0].publicId").value(appId))

        mockMvc.perform(post("/v1/admin/api-keys/$requestId/revoke").cookie(cookie)).andExpect(status().isNoContent)
        upload(key).andExpect(status().isUnauthorized)
        uploadFromWebsite("app" to appId, "contributorId" to webContributorId).andExpect(status().isBadRequest)

        // GET requests stay open
        mockMvc.perform(get("/v1/vessels/recent")).andExpect(status().isOk)
    }

    @Test
    fun `Imported vessels Should exist without photos, and be completed but never overwritten`() {
        val cookie = adminCookie()

        fun import(csv: String) =
            mockMvc
                .perform(
                    multipart("/v1/admin/vessels/import")
                        .file(MockMultipartFile("file", "fleet.csv", "text/csv", csv.toByteArray()))
                        .cookie(cookie),
                ).andExpect(status().isOk)

        // An export of the EU fleet register: extra columns, quoted fields, a vessel's events on several lines, a vessel
        // that left the fleet
        import(
            """
            Country Code;CFR;Event Code;Registration Nbr;Ext. Marking;Vessel Name;Port Code;Port Name
            FRA;FRA000752221;CST;752221;"LO 752221";;FRLRT;Lorient
            FRA;FRA000752221;MOD;752221;"LO 752221";LES MENHIRS;FRLRT;Lorient
            FRA;FRA000425329;CST;425329;LO 425329;MIREN;FRLRT;Lorient
            FRA;NOT-A-CFR;CST;1;X 1;BAD;;
            FRA;FRA000111111;CST;111111;LO 111111;OLD BOAT;FRLRT;Lorient
            FRA;FRA000111111;RET;111111;LO 111111;OLD BOAT;FRLRT;Lorient
            """.trimIndent(),
        ).andExpect(jsonPath("$.read").value(6))
            .andExpect(jsonPath("$.created").value(2))
            .andExpect(jsonPath("$.outOfFleet").value(1))
            .andExpect(jsonPath("$.skipped").value(1))
            .andExpect(jsonPath("$.errors[0]").value(containsString("Line 5")))
        mockMvc.perform(get("/v1/cfr/FRA000111111")).andExpect(status().isNotFound)

        mockMvc
            .perform(get("/v1/cfr/FRA000752221"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.name").value("LES MENHIRS"))
            .andExpect(jsonPath("$.registration").value("LO 752221"))
            .andExpect(jsonPath("$.port").value("Lorient"))
            .andExpect(jsonPath("$.photos").isEmpty)
        assertThat(
            mockMvc
                .perform(get("/vessels/cfr/FRA000752221"))
                .andReturn()
                .response.contentAsString,
        ).contains("<h1>LES MENHIRS</h1>")
            .contains("LO 752221, Lorient")
            .contains("No photo yet")
            .contains("noindex")
        mockMvc.perform(get("/v1/search").param("q", "lo752221")).andExpect(jsonPath("$[0].cfr").value("FRA000752221"))
        mockMvc.perform(get("/v1/search").param("q", "lorient")).andExpect(jsonPath("$.length()").value(2))
        assertThat(
            mockMvc
                .perform(get("/sitemap-vessels-1.xml"))
                .andReturn()
                .response.contentAsString,
        ).doesNotContain("<loc>http://localhost/vessels/cfr/FRA000752221</loc>")

        // A second import (simple format) fills in missing data only
        import(
            """
            cfr,mmsi,name,registration,port
            FRA000752221,,Another name,,
            FRA000425329,,MIREN,LO 425329,Lorient
            ,227000888,Sans CFR,,Étel
            """.trimIndent(),
        ).andExpect(jsonPath("$.created").value(1))
            .andExpect(jsonPath("$.updated").value(0))
            .andExpect(jsonPath("$.unchanged").value(2))
        mockMvc.perform(get("/v1/cfr/FRA000752221")).andExpect(jsonPath("$.name").value("LES MENHIRS"))
        mockMvc.perform(get("/v1/mmsi/227000888")).andExpect(jsonPath("$.port").value("Étel"))

        // Only the admin can import
        mockMvc
            .perform(
                multipart(
                    "/v1/admin/vessels/import",
                ).file(MockMultipartFile("file", "f.csv", "text/csv", "cfr\n".toByteArray())),
            ).andExpect(status().isUnauthorized)
    }

    @Test
    fun `A photo sent with both keys Should give both keys to its vessel, unless they belong to another vessel`() {
        val cookie = adminCookie()

        fun send(
            path: String,
            vararg params: Pair<String, String>,
        ) = mockMvc.perform(
            multipart(path)
                .header("Sec-Fetch-Site", "same-origin")
                .file(MockMultipartFile("file", "boat.jpg", "image/jpeg", TestImages.create(1200, 800)))
                .param("credit", "J. Le Bihan")
                .param("licence", "CC-BY-4.0")
                .apply { params.forEach { (name, value) -> param(name, value) } },
        )

        val id =
            Regex("\"id\":(\\d+)")
                .find(
                    send("/v1/cfr/FRA000911288/photos", "mmsi" to "227000911", "vesselName" to "JULIEN COLEOU")
                        .andExpect(status().isCreated)
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc
            .perform(get("/v1/admin/queue").cookie(cookie))
            .andExpect(jsonPath("$.photos[?(@.photo.id == $id)].photo.submittedOtherKey").value("227000911"))
        mockMvc.perform(post("/v1/admin/photos/$id/approve").cookie(cookie)).andExpect(status().isNoContent)
        mockMvc
            .perform(get("/v1/mmsi/227000911"))
            .andExpect(jsonPath("$.cfr").value("FRA000911288"))
            .andExpect(jsonPath("$.name").value("JULIEN COLEOU"))

        // A mistyped MMSI is refused at once
        send("/v1/cfr/FRA000911288/photos", "mmsi" to "227000999").andExpect(status().isConflict)
        send("/v1/mmsi/227000911/photos", "cfr" to "FRA00091128").andExpect(status().isBadRequest)
    }

    @Test
    fun `Imported photos Should be published without review, once`() {
        val cookie = adminCookie()
        `when`(imageDownloader.download(anyString())).thenReturn(TestImages.create(1600, 1000))

        fun import(csv: String) =
            mockMvc
                .perform(
                    multipart("/v1/admin/photos/import")
                        .file(MockMultipartFile("file", "photos.csv", "text/csv", csv.toByteArray()))
                        .cookie(cookie),
                ).andExpect(status().isAccepted)

        fun waitForImport(): String {
            repeat(100) {
                val status =
                    mockMvc
                        .perform(get("/v1/admin/photos/import").cookie(cookie))
                        .andReturn()
                        .response.contentAsString
                if (status.contains("\"isRunning\":false")) {
                    return status
                }
                Thread.sleep(100)
            }
            throw AssertionError("The import did not finish.")
        }

        // A Commons export: extra columns, a quoted description over several lines, licences as labels or SPDX
        val csv =
            """
            mmsi,cfr,vessel_name,ovp_licence,licence,author,file_page,image_1600_url,date,title,note
            227000777,,Ar Men,,CC BY-SA 3.0,Jane Doe,https://commons.wikimedia.org/wiki/File:A.jpg,https://upload.wikimedia.org/a.jpg,2012-08-25 14:03:11,"Ar Men
            in Douarnenez"
            227000778,FRA000778778,Penn Ar Bed,CC-BY-4.0,CC BY 4.0,"Doe, John",https://commons.wikimedia.org/wiki/File:B.jpg,https://upload.wikimedia.org/b.jpg,,,Under a former name
            227000779,,No author,,CC0,,https://commons.wikimedia.org/wiki/File:C.jpg,https://upload.wikimedia.org/c.jpg,,
            """.trimIndent()
        import(csv)
            .andExpect(jsonPath("$.total").value(2))
            .andExpect(jsonPath("$.invalid").value(1))
            .andExpect(jsonPath("$.errors[0]").value("Line 5: no author."))
        assertThat(waitForImport()).contains("\"imported\":2")

        mockMvc
            .perform(get("/v1/mmsi/227000777"))
            .andExpect(jsonPath("$.name").value("Ar Men"))
            .andExpect(jsonPath("$.photos[0].licence").value("CC-BY-SA-3.0"))
            .andExpect(jsonPath("$.photos[0].credit").value("Jane Doe"))
            .andExpect(jsonPath("$.photos[0].takenOn").value("2012-08-25"))
            .andExpect(jsonPath("$.photos[0].source").value("https://commons.wikimedia.org/wiki/File:A.jpg"))
        mockMvc
            .perform(get("/v1/cfr/FRA000778778"))
            .andExpect(jsonPath("$.mmsi").value("227000778"))
            .andExpect(jsonPath("$.photos[0].credit").value("Doe, John"))
            .andExpect(jsonPath("$.photos[0].note").value("Under a former name"))

        // Running the same file again (e.g. after a restart) does not duplicate the photos
        import(csv)
        assertThat(waitForImport()).contains("\"imported\":0").contains("\"alreadyImported\":2")
        mockMvc.perform(get("/v1/mmsi/227000777")).andExpect(jsonPath("$.photos.length()").value(1))

        // Only the admin can import
        mockMvc
            .perform(
                multipart(
                    "/v1/admin/photos/import",
                ).file(MockMultipartFile("file", "f.csv", "text/csv", csv.toByteArray())),
            ).andExpect(status().isUnauthorized)

        // Notes are set on published photos, or removed by an empty note
        val notes =
            """
            cfr,mmsi,n,note
            ,227000777,1,"Photographed under its former name AR MEN II"
            FRA000778778,,1,
            FRA000000001,,1,Unknown photo
            """.trimIndent()
        mockMvc
            .perform(
                multipart("/v1/admin/photos/notes")
                    .file(MockMultipartFile("file", "notes.csv", "text/csv", notes.toByteArray()))
                    .cookie(cookie),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.updated").value(2))
            .andExpect(jsonPath("$.errors[0]").value("Line 4: no photo 1 for CFR FRA000000001."))
        mockMvc
            .perform(get("/v1/mmsi/227000777"))
            .andExpect(jsonPath("$.photos[0].note").value("Photographed under its former name AR MEN II"))
        mockMvc.perform(get("/v1/cfr/FRA000778778")).andExpect(jsonPath("$.photos[0].note").isEmpty)
        assertThat(
            mockMvc
                .perform(get("/vessels/mmsi/227000777"))
                .andReturn()
                .response.contentAsString,
        ).contains("Photographed under its former name AR MEN II")
        mockMvc
            .perform(
                multipart("/v1/admin/photos/notes")
                    .file(MockMultipartFile("file", "notes.csv", "text/csv", notes.toByteArray())),
            ).andExpect(status().isUnauthorized)
    }

    @Test
    fun `Register data Should be imported, then replaced by a newer export without overwriting the name`() {
        val cookie = adminCookie()

        fun import(
            name: String,
            length: String,
        ) = mockMvc
            .perform(
                multipart("/v1/admin/vessels/import")
                    .file(
                        MockMultipartFile(
                            "file",
                            "fleet.csv",
                            "text/csv",
                            (
                                "CFR;Name of Vessel;Vessel Type;Year of Construction;LOA (m);" +
                                    "Power of Main Engine (kW);Tonnage GT;Main Fishing Gear;" +
                                    "Subsidiary Fishing Gear 1;Subsidiary Fishing Gear 2;IRCS\n" +
                                    "FRA000700001;$name;TO;1998;$length;331.00;139.46;OTB;NO;GNS;FHZV\n"
                            ).toByteArray(),
                        ),
                    ).cookie(cookie),
            ).andExpect(status().isOk)

        import("LES MENHIRS", "22.00").andExpect(jsonPath("$.created").value(1))
        mockMvc
            .perform(get("/v1/cfr/FRA000700001"))
            .andExpect(jsonPath("$.register.vesselType").value("TO"))
            .andExpect(jsonPath("$.countryCode").value("FR"))
            .andExpect(jsonPath("$.register.yearBuilt").value(1998))
            .andExpect(jsonPath("$.register.lengthMeters").value(22.0))
            .andExpect(jsonPath("$.register.enginePowerKw").value(331.0))
            .andExpect(jsonPath("$.register.tonnageGt").value(139.46))
            .andExpect(jsonPath("$.register.mainGear").value("OTB"))
            .andExpect(jsonPath("$.register.otherGears[*]").value(org.hamcrest.Matchers.contains("GNS")))
            .andExpect(jsonPath("$.register.callSign").value("FHZV"))
            .andExpect(
                jsonPath("$.register.importedOn").value(
                    java.time.LocalDate
                        .now()
                        .toString(),
                ),
            )

        // Same data: nothing to update
        import("LES MENHIRS", "22.00").andExpect(jsonPath("$.updated").value(0))
        // Lengthened, and renamed in the file: the length is replaced, the name kept
        import("OTHER NAME", "24.50").andExpect(jsonPath("$.updated").value(1))
        mockMvc
            .perform(get("/v1/cfr/FRA000700001"))
            .andExpect(jsonPath("$.name").value("LES MENHIRS"))
            .andExpect(jsonPath("$.register.lengthMeters").value(24.5))
        assertThat(
            mockMvc
                .perform(get("/vessels/cfr/FRA000700001"))
                .andReturn()
                .response.contentAsString,
        ).contains("Built in 1998 · 24.5 m · 331 kW · 139.46 GT · main gear Bottom otter trawls (OTB) · call sign FHZV")
            .contains("<title>LES MENHIRS (CFR FRA000700001) — vessel photos · Trawler | Open Vessel Photos</title>")
            .contains(
                "LES MENHIRS is a trawler of 24.5 m, built in 1998, under the flag of France. " +
                    "Main gear: bottom otter trawls.",
            )
            // Described by the register: indexed without photo, its summary in its description
            .doesNotContain("noindex")
            .contains(
                """<meta name="description" content="LES MENHIRS is a trawler of 24.5 m, built in 1998, under the """ +
                    """flag of France. Main gear: bottom otter trawls. CFR FRA000700001. No photo yet: contribute """ +
                    """the first one." />""",
            )
        assertThat(
            mockMvc
                .perform(get("/sitemap-vessels-without-photos.xml"))
                .andReturn()
                .response.contentAsString,
        ).contains("<loc>http://localhost/vessels/cfr/FRA000700001</loc>")
            .contains("<loc>http://localhost/fr/vessels/cfr/FRA000700001</loc>")
            // Without register data
            .doesNotContain("FRA000752221")
        mockMvc
            .perform(get("/sitemap.xml"))
            .andExpect(
                content().string(
                    containsString(
                        "<loc>http://localhost/sitemap-vessels-without-photos.xml</loc>",
                    ),
                ),
            )
    }

    @Test
    fun `A quartier d'immatriculation with photos Should have its own indexed page, linked and in the sitemap`() {
        val cookie = adminCookie()
        mockMvc
            .perform(
                multipart("/v1/admin/vessels/import")
                    .file(
                        MockMultipartFile(
                            "file",
                            "fleet.csv",
                            "text/csv",
                            (
                                "Country Code;CFR;Event Code;Ext. Marking;Vessel Name;Port Code;Port Name\n" +
                                    "FRA;FRA000800001;CST;GV 800001;AR GWENILI;FRGVC;Le Guilvinec\n" +
                                    "FRA;FRA000800002;CST;GV 800002;BREIZH IZEL;FRGVC;Le Guilvinec\n" +
                                    "FRA;FRA000800003;CST;AY 800003;KAN AR MOR;FRAUY;Auray\n"
                            ).toByteArray(),
                        ),
                    ).cookie(cookie),
            ).andExpect(status().isOk)
        submitPhoto("cfr", "FRA000800001")
        val photoId =
            Regex(""""id":(\d+),"number":null,"submittedKeyType":"cfr","submittedKey":"FRA000800001"""")
                .find(
                    mockMvc
                        .perform(get("/v1/admin/queue").cookie(cookie))
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/photos/$photoId/approve").cookie(cookie)).andExpect(status().isNoContent)

        assertThat(
            mockMvc
                .perform(get("/vessels").param("port", "Le Guilvinec"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString,
        ).contains("<h1>Vessels registered in Le Guilvinec</h1>")
            .contains("""<link rel="canonical" href="http://localhost/vessels?port=Le+Guilvinec" />""")
            .contains("""<link rel="alternate" hreflang="fr" href="http://localhost/fr/vessels?port=Le+Guilvinec" />""")
            .contains(""""@type":"CollectionPage"""")
            .contains("""<li><a href="/vessels/cfr/FRA000800001">AR GWENILI</a>""")
            .doesNotContain("noindex")
        assertThat(
            mockMvc
                .perform(get("/fr/vessels").param("port", "Le Guilvinec"))
                .andReturn()
                .response.contentAsString,
        ).contains("<h1>Navires du quartier d’immatriculation du Guilvinec</h1>")
            .contains("""<link rel="canonical" href="http://localhost/fr/vessels?port=Le+Guilvinec" />""")
        // Without vessel with photos, or with another filter: not indexed
        assertThat(
            mockMvc
                .perform(get("/fr/vessels").param("port", "Auray"))
                .andReturn()
                .response.contentAsString,
        ).contains("<h1>Navires du quartier d’immatriculation d’Auray</h1>")
            .contains("noindex")
        assertThat(
            mockMvc
                .perform(get("/vessels").param("port", "Le Guilvinec").param("flag", "FRA"))
                .andReturn()
                .response.contentAsString,
        ).contains("noindex")
            .doesNotContain("""rel="canonical"""")

        // Linked from the vessel pages of the quartier, with photos or with a related vessel with photos
        assertThat(
            mockMvc
                .perform(get("/vessels/cfr/FRA000800001"))
                .andReturn()
                .response.contentAsString,
        ).contains("""GV 800001, <a href="/vessels?port=Le+Guilvinec">Le Guilvinec</a>""")
        assertThat(
            mockMvc
                .perform(get("/fr/vessels/cfr/FRA000800002"))
                .andReturn()
                .response.contentAsString,
        ).contains("""GV 800002, <a href="/fr/vessels?port=Le+Guilvinec">Le Guilvinec</a>""")
        assertThat(
            mockMvc
                .perform(get("/vessels/cfr/FRA000800003"))
                .andReturn()
                .response.contentAsString,
        ).contains("AY 800003, Auray")
            .doesNotContain("port=Auray")

        assertThat(
            mockMvc
                .perform(get("/sitemap-pages.xml"))
                .andReturn()
                .response.contentAsString,
        ).contains("<loc>http://localhost/vessels?port=Le+Guilvinec</loc>")
            .contains("<loc>http://localhost/fr/vessels?port=Le+Guilvinec</loc>")
            .doesNotContain("port=Auray")
    }

    @Test
    fun `Search engines Should be told of a new photo, by the feed, the sitemap index and IndexNow`() {
        val cookie = adminCookie()
        submitPhoto("cfr", "FRA000810001", "FEED BOAT")
        val photoId =
            Regex(""""id":(\d+),"number":null,"submittedKeyType":"cfr","submittedKey":"FRA000810001"""")
                .find(
                    mockMvc
                        .perform(get("/v1/admin/queue").cookie(cookie))
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/photos/$photoId/approve").cookie(cookie)).andExpect(status().isNoContent)

        // IndexNow: told, but disabled without key
        assertThat(
            org.mockito.Mockito
                .mockingDetails(indexNowNotifier)
                .invocations
                .filter { it.method.name == "vesselChanged" }
                .map { (it.arguments[0] as Vessel).cfr },
        ).contains("FRA000810001")
        mockMvc.perform(get("/indexnow-key.txt")).andExpect(status().isNotFound)

        // Each sitemap with the day it last changed
        val today = java.time.LocalDate.now()
        assertThat(
            mockMvc
                .perform(get("/sitemap.xml"))
                .andReturn()
                .response.contentAsString,
        ).contains("<sitemap><loc>http://localhost/sitemap-pages.xml</loc><lastmod>$today</lastmod></sitemap>")
            .contains("<sitemap><loc>http://localhost/sitemap-vessels-1.xml</loc><lastmod>$today</lastmod></sitemap>")

        // The feed of the latest photos, linked from every page
        mockMvc
            .perform(get("/feed.xml"))
            .andExpect(status().isOk)
            .andExpect(content().contentTypeCompatibleWith("application/atom+xml"))
        assertThat(
            mockMvc
                .perform(get("/feed.xml"))
                .andReturn()
                .response.contentAsString,
        ).contains("""<feed xmlns="http://www.w3.org/2005/Atom" xml:lang="en">""")
            .contains("<id>http://localhost/vessels/cfr/FRA000810001#photo-1</id>")
            .contains("<title>FEED BOAT, by J. Le Bihan</title>")
            .contains("""<link rel="alternate" type="text/html" href="http://localhost/vessels/cfr/FRA000810001"/>""")
            .contains("/v1/cfr/FRA000810001/photos/1/feed-boat.jpg?size=800")
        assertThat(
            mockMvc
                .perform(get("/fr/feed.xml"))
                .andReturn()
                .response.contentAsString,
        ).contains("""xml:lang="fr"""")
            .contains("<id>http://localhost/fr/vessels/cfr/FRA000810001#photo-1</id>")
        assertThat(
            mockMvc
                .perform(get("/fr/vessels/cfr/FRA000810001"))
                .andReturn()
                .response.contentAsString,
        ).contains(
            """<link rel="alternate" type="application/atom+xml" title="Open Vessel Photos" """ +
                """href="http://localhost/fr/feed.xml" />""",
        )
    }

    @Test
    fun `Wikidata data Should complete a vessel with photos found by its MMSI, without its own name`() {
        submitPhoto("mmsi", "366904950", "USS Chiwawa")
        val cookie = adminCookie()
        val photoId =
            Regex(
                """"id":(\d+),"number":null,"submittedKeyType":"mmsi","submittedKey":"366904950"""",
            ).find(
                mockMvc
                    .perform(get("/v1/admin/queue").cookie(cookie))
                    .andReturn()
                    .response.contentAsString,
            )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/photos/$photoId/approve").cookie(cookie)).andExpect(status().isNoContent)
        `when`(wikidataClient.findByMmsi(org.mockito.ArgumentMatchers.anyCollection())).thenReturn(
            mapOf(
                "366904950" to
                    WikidataData(
                        id = "Q7868346",
                        imo = "5385625",
                        shipTypeEn = "replenishment oiler",
                        shipTypeFr = "pétrolier ravitailleur",
                        yearBuilt = 1942,
                        lengthMeters = 152.9,
                        otherNames = listOf("USS Chiwawa", "Lee A. Tregurtha", "Samoset"),
                    ),
            ),
        )

        mockMvc.perform(post("/v1/admin/vessels/wikidata").cookie(cookie)).andExpect(status().isAccepted)
        // The import runs in the background
        var attempts = 0
        while (
            attempts++ < 50 &&
            mockMvc
                .perform(get("/v1/admin/vessels/wikidata").cookie(cookie))
                .andReturn()
                .response.contentAsString
                .contains(""""isRunning":true""")
        ) {
            Thread.sleep(100)
        }

        mockMvc
            .perform(get("/v1/mmsi/366904950"))
            .andExpect(jsonPath("$.wikidata.id").value("Q7868346"))
            // From the MMSI's MID
            .andExpect(jsonPath("$.countryCode").value("US"))
            .andExpect(jsonPath("$.wikidata.url").value("https://www.wikidata.org/wiki/Q7868346"))
            .andExpect(jsonPath("$.wikidata.imo").value("5385625"))
            .andExpect(jsonPath("$.wikidata.yearBuilt").value(1942))
            // Its own name is left out
            .andExpect(
                jsonPath("$.wikidata.otherNames[*]").value(
                    org.hamcrest.Matchers.contains("Lee A. Tregurtha", "Samoset"),
                ),
            )
        assertThat(
            mockMvc
                .perform(get("/vessels/mmsi/366904950"))
                .andReturn()
                .response.contentAsString,
        ).contains(
            "<title>USS Chiwawa / Lee A. Tregurtha (MMSI 366904950) — 1 photo · Replenishment oiler " +
                "| Open Vessel Photos</title>",
        ).contains("<p>MMSI 366904950, IMO 5385625</p>")
            .contains(
                "USS Chiwawa is a replenishment oiler of 152.9 m, built in 1942, under the flag of United States.",
            ).contains("Also known as Lee A. Tregurtha, Samoset")
            .contains(""""sameAs":"https://www.wikidata.org/wiki/Q7868346"""")
        assertThat(
            mockMvc
                .perform(get("/fr/vessels/mmsi/366904950"))
                .andReturn()
                .response.contentAsString,
        ).contains("· Pétrolier ravitailleur | Open Vessel Photos</title>")
    }

    @Test
    fun `Usage statistics Should count images by the site showing them, and API calls by key`() {
        val cookie = adminCookie()
        val id =
            Regex("\"id\":(\\d+)")
                .find(
                    mockMvc
                        .perform(
                            multipart("/v1/mmsi/227000555/photos")
                                .header("Sec-Fetch-Site", "same-origin")
                                .file(MockMultipartFile("file", "boat.jpg", "image/jpeg", TestImages.create(800, 600)))
                                .param("credit", "J. Le Bihan")
                                .param("licence", "CC-BY-4.0"),
                        ).andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        mockMvc.perform(post("/v1/admin/photos/$id/approve").cookie(cookie)).andExpect(status().isNoContent)
        mockMvc.perform(
            post("/v1/api-key-requests")
                .contentType(MediaType.APPLICATION_JSON)
                .content(
                    """{"name":"Stats app","email":"stats@example.org","intendedUse":"Count the calls of this key"}""",
                ),
        )
        val requestId =
            Regex(""""id":(\d+),"name":"Stats app"""")
                .find(
                    mockMvc
                        .perform(get("/v1/admin/queue").cookie(cookie))
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]
        val key =
            Regex(""""key":"(ovp_[A-Za-z0-9_-]+)"""")
                .find(
                    mockMvc
                        .perform(post("/v1/admin/api-keys/$requestId/approve").cookie(cookie))
                        .andReturn()
                        .response.contentAsString,
                )!!
                .groupValues[1]

        // An <img> on another site (twice), on this site, a call with the key, one with an invalid key, a 404
        repeat(2) {
            mockMvc
                .perform(get("/v1/mmsi/227000555.jpg").header("Referer", "https://www.stats-test.example/fleet"))
                .andExpect(status().isOk)
        }
        mockMvc.perform(get("/v1/mmsi/227000555.jpg").header("Referer", "http://localhost/vessels/mmsi/227000555"))
        mockMvc.perform(get("/v1/mmsi/227000555").header("x-api-key", key)).andExpect(status().isOk)
        // A photo downloaded by the application's server, with its key
        mockMvc.perform(get("/v1/mmsi/227000555.jpg").header("x-api-key", key)).andExpect(status().isOk)
        mockMvc.perform(get("/v1/mmsi/227000555").header("x-api-key", "ovp_wrong")).andExpect(status().isOk)
        mockMvc.perform(get("/v1/mmsi/227000000.jpg").header("Referer", "https://not-counted.example/"))
        recordUsage.flush()

        mockMvc
            .perform(get("/v1/admin/usage").cookie(cookie))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.days").value(30))
            .andExpect(jsonPath("$.daily.length()").value(30))
            // At least the vessel of this test's photo, created today
            .andExpect(jsonPath("$.daily[29].vesselsAdded").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.vesselsAdded").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.imageSources[?(@.source == 'stats-test.example')].count").value(2))
            .andExpect(jsonPath("$.imageSources[?(@.source == 'not-counted.example')]").isEmpty)
            .andExpect(jsonPath("$.apiKeys[?(@.name == 'Stats app')].calls").value(1))
            .andExpect(jsonPath("$.apiKeys[?(@.name == 'Stats app')].imageViews").value(1))
        assertThat(
            mockMvc
                .perform(get("/v1/admin/usage").cookie(cookie))
                .andReturn()
                .response.contentAsString,
        ).contains("\"source\":\"website\"")

        mockMvc.perform(get("/v1/admin/usage")).andExpect(status().isUnauthorized)
    }

    @Test
    fun `Usage statistics Should count the page views and the usage of each website apart`() {
        val cookie = adminCookie()

        fun pageView(
            path: String,
            host: String = "localhost",
        ) = post("/v1/page-views")
            .with { it.apply { serverName = host } }
            .header("Sec-Fetch-Site", "same-origin")
            .contentType(MediaType.APPLICATION_JSON)
            .content("""{"path":"$path"}""")

        repeat(2) { mockMvc.perform(pageView("/vessels/mmsi/227000555?tab=photos")).andExpect(status().isNoContent) }
        mockMvc.perform(pageView("/ports/stats-port/", Site.PORTS_LOCAL_HOST)).andExpect(status().isNoContent)
        mockMvc.perform(pageView("https://elsewhere.example/")).andExpect(status().isBadRequest)
        // Not from the websites' own pages
        mockMvc
            .perform(
                post("/v1/page-views")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("""{"path":"/forged"}"""),
            ).andExpect(status().isUnauthorized)
        // An API call from a page of the ports site
        mockMvc.perform(get("/v1/ports").header("Referer", "http://ports.localhost/ports/stats-port"))
        recordUsage.flush()

        mockMvc
            .perform(get("/v1/admin/usage").cookie(cookie))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.sites.length()").value(2))
            .andExpect(jsonPath("$.sites[0].site").value("OPEN_VESSEL_PHOTOS"))
            .andExpect(jsonPath("$.sites[0].topPages[?(@.path == '/vessels/mmsi/227000555')].count").value(2))
            .andExpect(jsonPath("$.sites[0].topPages[?(@.path == '/forged')]").isEmpty)
            .andExpect(jsonPath("$.sites[0].daily.length()").value(30))
            .andExpect(jsonPath("$.sites[1].site").value("LA_PECHE_FRANCAISE"))
            .andExpect(jsonPath("$.sites[1].topPages[?(@.path == '/ports/stats-port')].count").value(1))
            .andExpect(jsonPath("$.sites[1].apiCalls").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
            .andExpect(jsonPath("$.apiSources[?(@.source == 'ports-website')]").isNotEmpty)
    }

    @Test
    fun `Imported home ports Should be on the ports API and the ports site, served on its own host only`() {
        val cookie = adminCookie()

        fun import(
            path: String,
            csv: String,
        ) = mockMvc
            .perform(
                multipart(path)
                    .file(MockMultipartFile("file", "ports.csv", "text/csv", csv.toByteArray()))
                    .cookie(cookie),
            ).andExpect(status().isOk)

        fun onPortsHost(path: String) = get(path).with { it.apply { serverName = Site.PORTS_LOCAL_HOST } }

        mockMvc
            .perform(
                multipart("/v1/admin/vessels/import")
                    .file(
                        MockMultipartFile(
                            "file",
                            "f.csv",
                            "text/csv",
                            "cfr,name,Main fishing gear\nFRA000900001,KER ARMOR,OTB".toByteArray(),
                        ),
                    ).cookie(cookie),
            ).andExpect(status().isOk)
        import(
            "/v1/admin/ports/home-ports/import",
            """
            cfr,vessel_name,port_locode,port_name,port_country,observations_total,observations_at_port,share,mean_distance_km,other_ports
            FRA000900001,KER ARMOR,FRQUY,Erquy,FR,5,5,1.0,1.25,
            FRA000900002,"TROUZ AR MOR",FRQUY,Erquy,FR,5,4,1.0,0.8,
            FRA000900003,LE VIEUX LOUP,FRCBT,Capbreton,FR,5,5,1.0,2.32,
            FRA000900005,ARIEL,FRLRH-0015,CHEF-DE-BAIE,FR,5,5,1.0,0.5,
            FRA000900004,NOWHERE,,,,1,1,0,,
            NOT-A-CFR,BAD,FRQUY,Erquy,FR,5,5,1.0,1.0,
            """.trimIndent(),
        ).andExpect(jsonPath("$.imported").value(4))
            .andExpect(jsonPath("$.ports").value(3))
            .andExpect(jsonPath("$.withoutPort").value(1))
            .andExpect(jsonPath("$.skipped").value(1))
        import(
            "/v1/admin/ports/positions/import",
            "locode,latitude,longitude\nFRQUY,48.633,-2.467\nFRLRH-0015,46.15,-1.15\nFRZZZ,1,1\nFRCBT,x,1",
        ).andExpect(jsonPath("$.updated").value(2))
            .andExpect(jsonPath("$.unknown").value(1))
            .andExpect(jsonPath("$.skipped").value(1))

        mockMvc
            .perform(get("/v1/ports"))
            .andExpect(jsonPath("$.length()").value(3))
            .andExpect(jsonPath("$[0].name").value("CHEF-DE-BAIE"))
            .andExpect(jsonPath("$[1].name").value("Capbreton"))
            .andExpect(jsonPath("$[1].latitude").doesNotExist())
            .andExpect(jsonPath("$[2].locode").value("FRQUY"))
            .andExpect(jsonPath("$[2].latitude").value(48.633))
            .andExpect(jsonPath("$[2].vesselCount").value(2))
            // By main gear, from the fleet register, for the vessels known by Open Vessel Photos
            .andExpect(jsonPath("$[2].gearCounts.OTB").value(1))
            .andExpect(jsonPath("$[1].gearCounts").isEmpty)
        mockMvc
            .perform(get("/v1/ports/frquy"))
            .andExpect(jsonPath("$.port.name").value("Erquy"))
            .andExpect(jsonPath("$.vessels[0].name").value("KER ARMOR"))
            .andExpect(jsonPath("$.vessels[0].pageUrl").value("http://localhost/vessels/cfr/FRA000900001"))
            .andExpect(jsonPath("$.vessels[1].name").value("TROUZ AR MOR"))
            .andExpect(jsonPath("$.vessels[1].pageUrl").doesNotExist())
            .andExpect(jsonPath("$.vessels[1].observationsAtPort").value(4))
        // Vessels by name or CFR prefix, with their port; at least 2 characters
        mockMvc
            .perform(get("/v1/ports/vessels").param("q", "armor"))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].name").value("KER ARMOR"))
            .andExpect(jsonPath("$[0].portLocode").value("FRQUY"))
            .andExpect(jsonPath("$[0].portName").value("Erquy"))
        mockMvc.perform(get("/v1/ports/vessels").param("q", "fra0009000")).andExpect(jsonPath("$.length()").value(4))
        mockMvc.perform(get("/v1/ports/vessels").param("q", "k")).andExpect(jsonPath("$.length()").value(0))

        // Fish auction sales, from FranceAgriMer's workbook: Erquy matches its port by name, La Rochelle by its alias
        mockMvc
            .perform(
                multipart("/v1/admin/ports/auction-sales/import")
                    .file(
                        MockMultipartFile(
                            "file",
                            "ventes.xlsm",
                            "application/octet-stream",
                            TestWorkbooks.auctionSales(),
                        ),
                    ).cookie(cookie),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.year").value(2025))
            .andExpect(jsonPath("$.auctions").value(2))
            .andExpect(jsonPath("$.unmatched.length()").value(0))
        mockMvc
            .perform(get("/v1/ports/FRQUY"))
            .andExpect(jsonPath("$.auction.name").value("Erquy"))
            .andExpect(jsonPath("$.auction.quantityTonnes").value(120.0))
            .andExpect(jsonPath("$.auction.previousQuantityTonnes").value(100.0))
            // "Autres espèces" is not a species
            .andExpect(jsonPath("$.auction.species.length()").value(1))
            .andExpect(jsonPath("$.auction.species[0].name").value("Bar"))
            .andExpect(jsonPath("$.auction.species[0].priceEurosPerKg").value(15.0))
            .andExpect(jsonPath("$.auction.species[0].monthlyQuantitiesTonnes.length()").value(12))
            // Without monthly sales at the auction, the season of the species in France
            .andExpect(jsonPath("$.auction.species[0].seasonScope").value("FRANCE"))
            .andExpect(jsonPath("$.auction.seasonYears").doesNotExist())
        mockMvc.perform(get("/v1/ports/FRLRH-0015")).andExpect(jsonPath("$.auction.name").value("La Rochelle"))
        // Monthly sales of the auctions, from FranceAgriMer's VISIONet series: the season of the bar at Erquy
        val monthlySales =
            "Criée;Code FAO;Espèce;Année;Mois;Quantités;Montant\n" +
                listOf(2023, 2024)
                    .flatMap { year ->
                        (1..12).map { month ->
                            "Erquy;BSS;BAR COMMUN OU EUROPEEN;$year;$month;${month * 1000};0\n"
                        }
                    }.joinToString("") +
                "Dunkerque;BSS;BAR COMMUN OU EUROPEEN;2024;1;10;0\n"
        mockMvc
            .perform(
                multipart("/v1/admin/ports/auction-monthly-sales/import")
                    .file(
                        MockMultipartFile(
                            "file",
                            "SCR-MER-mensuel-A20-25.csv",
                            "text/csv",
                            monthlySales.toByteArray(Charsets.ISO_8859_1),
                        ),
                    ).cookie(cookie),
            ).andExpect(status().isOk)
            .andExpect(jsonPath("$.from").value("2023-01"))
            .andExpect(jsonPath("$.to").value("2024-12"))
            .andExpect(jsonPath("$.auctions").value(2))
            .andExpect(jsonPath("$.unmatched[0]").value("Dunkerque"))
        mockMvc
            .perform(get("/v1/ports/FRQUY"))
            .andExpect(jsonPath("$.auction.species[0].seasonScope").value("AUCTION"))
            .andExpect(jsonPath("$.auction.species[0].monthlyQuantitiesTonnes[11]").value(12.0))
            .andExpect(jsonPath("$.auction.seasonYears.from").value(2023))
            .andExpect(jsonPath("$.auction.seasonYears.to").value(2024))
        mockMvc.perform(get("/v1/ports/data-quality")).andExpect(jsonPath("$.seasonsLastYear").value(2024))
        // Without Global Fishing Watch token, no fishing activity map nor search of home ports
        mockMvc.perform(get("/v1/ports/fishing-effort")).andExpect(jsonPath("$.isEnabled").value(false))
        mockMvc.perform(get("/v1/ports/fishing-effort/2/1/1.png")).andExpect(status().isNotFound)
        mockMvc
            .perform(post("/v1/admin/ports/home-ports/from-port-visits").cookie(cookie))
            .andExpect(status().isBadRequest)
        mockMvc.perform(get("/v1/ports/FRQUY")).andExpect(jsonPath("$.vessels[0].homePortSource").value("IMPORT"))
        mockMvc
            .perform(post("/v1/admin/ports/fishing-activity").cookie(cookie))
            .andExpect(status().isBadRequest)
        mockMvc.perform(post("/v1/admin/ports/home-ports/check").cookie(cookie)).andExpect(status().isBadRequest)
        mockMvc
            .perform(
                get("/v1/admin/ports/home-ports/checks").cookie(cookie),
            ).andExpect(jsonPath("$.length()").value(0))
        mockMvc
            .perform(get("/v1/admin/ports/home-ports/checks.csv").cookie(cookie))
            .andExpect(content().string(startsWith("cfr,vessel_name,result,")))
        mockMvc.perform(get("/v1/admin/ports/home-ports/checks")).andExpect(status().isUnauthorized)
        mockMvc
            .perform(get("/v1/ports/FRQUY/fishing-effort").param("engin", "chalut-de-fond"))
            .andExpect(jsonPath("$.trackedVessels").value(0))
            .andExpect(jsonPath("$.cells.length()").value(0))
        mockMvc.perform(get("/v1/ports/FRQUY/fishing-effort").param("engin", "filets")).andExpect(status().isBadRequest)

        // On the map: the ports with an auction
        mockMvc
            .perform(get("/v1/ports"))
            .andExpect(jsonPath("$[0].auction.name").value("La Rochelle"))
            .andExpect(jsonPath("$[1].auction").doesNotExist())
            .andExpect(jsonPath("$[2].auction.name").value("Erquy"))
            .andExpect(jsonPath("$[2].auction.valueThousandEuros").value(400.0))
        mockMvc.perform(get("/v1/ports/FRCBT")).andExpect(jsonPath("$.auction").doesNotExist())
        // With the status of the stocks off the port (Ifremer): Erquy is in the Western Channel, where bass is in good state
        mockMvc
            .perform(get("/v1/ports/FRQUY"))
            .andExpect(jsonPath("$.auction.species[0].name").value("Bar"))
            .andExpect(jsonPath("$.auction.species[0].stockStatus.status").value("BON_ETAT"))
            .andExpect(
                jsonPath("$.auction.species[0].stockStatus.stocks[0].region").value(
                    "Manche Ouest – mer Celtique – Ouest Écosse",
                ),
            ).andExpect(jsonPath("$.auction.stockAssessment.edition").value(2025))
            // Bass has no TAC
            .andExpect(jsonPath("$.auction.species[0].quotas").doesNotExist())
            .andExpect(jsonPath("$.auction.fishingOpportunities").doesNotExist())
        // La Rochelle is in the Bay of Biscay: the TAC of sole there, with the quota of France (Council regulation)
        mockMvc
            .perform(get("/v1/ports/FRLRH-0015"))
            .andExpect(jsonPath("$.auction.species[?(@.name == 'Sole')].quotas[0].tacCode").value("SOL/8AB."))
            .andExpect(jsonPath("$.auction.species[?(@.name == 'Sole')].quotas[0].franceTonnes").value(2195.0))
            .andExpect(jsonPath("$.auction.fishingOpportunities.year").value(2026))

        // Owners, each with its source; a row without source is skipped
        import(
            "/v1/admin/ports/owners/import",
            """
            cfr,armateur,groupe,source
            FRA000900002,France Pélagique,Cornelis Vrolijk,https://bloomassociation.org/rapport.pdf
            FRA000900001,Sans source,,
            """.trimIndent(),
        ).andExpect(jsonPath("$.imported").value(1))
            .andExpect(jsonPath("$.skipped").value(1))
        mockMvc
            .perform(get("/v1/ports/FRQUY"))
            .andExpect(jsonPath("$.vessels[0].owner").doesNotExist())
            .andExpect(jsonPath("$.vessels[1].owner.name").value("France Pélagique"))
            .andExpect(jsonPath("$.vessels[1].owner.group").value("Cornelis Vrolijk"))
        mockMvc.perform(get("/v1/ports/FRXXX")).andExpect(status().isNotFound)
        mockMvc.perform(get("/v1/ports/FRLRH-0015")).andExpect(jsonPath("$.vessels[0].name").value("ARIEL"))

        // The ports site, on its own host: its pages are forwarded to /_ports
        mockMvc.perform(onPortsHost("/ports/erquy")).andExpect(forwardedUrl("/_ports/ports/erquy"))
        mockMvc.perform(onPortsHost("/v1/ports")).andExpect(status().isOk)
        // Called directly, the ports pages are not found, on any host
        mockMvc.perform(get("/_ports/ports/erquy")).andExpect(status().isNotFound)
        mockMvc.perform(onPortsHost("/_ports/ports/erquy")).andExpect(status().isNotFound)
        // Each port has a slug, for the URL of its page
        mockMvc
            .perform(get("/v1/ports"))
            .andExpect(jsonPath("$[0].slug").value("chef-de-baie"))
            .andExpect(jsonPath("$[2].slug").value("erquy"))

        // As forwarded: MockMvc does not follow forwards, so the pages are called without the filters
        val pages = MockMvcBuilders.webAppContextSetup(webApplicationContext).build()
        val portPage =
            pages
                .perform(onPortsHost("/_ports/ports/erquy"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString
        assertThat(portPage)
            .contains("""<html lang="fr">""")
            .contains("""<link rel="canonical" href="http://ports.localhost/ports/erquy" />""")
            .contains("""<meta property="og:site_name" content="La Pêche française" />""")
            .contains("""<a href="http://localhost/vessels/cfr/FRA000900001">KER ARMOR</a>""")
            .contains("<li>TROUZ AR MOR (CFR FRA000900002)</li>")
            .contains(
                "<title>Port de pêche d’Erquy : 2 navires, criée et chiffres 2025 | La Pêche française</title>",
            ).contains("<h1>Port de pêche d’Erquy</h1>")
            .contains(
                "basés au port d’Erquy : chalut de fond (1). Criée : 120 t vendues en 2025 pour 400 k€ (bar).",
            ).contains("<h2>Criée d’Erquy : ventes et prix 2025</h2>")
            .contains("""<li><a href="/especes/bar">Bar</a> : """)
            .contains("<h3>Combien de bateaux de pêche au port d’Erquy ?</h3>")
            .contains("\"@type\":\"FAQPage\"")
            .contains("\"@type\":\"BreadcrumbList\"")
            .contains("Mis à jour le <time datetime=")
            .doesNotContain("feed.xml")
        // The old URLs, by LOCODE, are moved to the slugs
        pages
            .perform(onPortsHost("/_ports/FRQUY"))
            .andExpect(status().isMovedPermanently)
            .andExpect(header().string("Location", "/ports/erquy"))
        pages
            .perform(onPortsHost("/_ports/frquy"))
            .andExpect(header().string("Location", "/ports/erquy"))
        pages
            .perform(onPortsHost("/_ports/ports/Erquy"))
            .andExpect(header().string("Location", "/ports/erquy"))
        pages.perform(onPortsHost("/_ports/FRXXX")).andExpect(status().isNotFound)
        pages.perform(onPortsHost("/_ports/ports/nowhere")).andExpect(status().isNotFound)
        pages.perform(onPortsHost("/_ports/vessels/cfr/FRA000900001")).andExpect(status().isNotFound)
        val home =
            pages
                .perform(onPortsHost("/_ports/"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString
        assertThat(home)
            .contains("<title>La Pêche française — chiffres et données de la pêche professionnelle</title>")
            .contains("""<a href="/ports/erquy">Erquy</a> : 2 navires""")
            .contains("<h3>Combien de bateaux de pêche en France ?</h3>")
            .contains("\"@type\":\"Dataset\"")
            .contains("\"contentUrl\":\"http://ports.localhost/donnees/ports.csv\"")
            .contains("\"@type\":\"FAQPage\"")
        pages
            .perform(onPortsHost("/_ports/robots.txt"))
            .andExpect(content().string(containsString("Disallow: /v1/")))
            .andExpect(content().string(containsString("Sitemap: http://ports.localhost/sitemap.xml")))
        pages
            .perform(onPortsHost("/_ports/sitemap.xml"))
            .andExpect(content().string(containsString("<loc>http://ports.localhost/ports/capbreton</loc><lastmod>")))
            .andExpect(content().string(containsString("<loc>http://ports.localhost/especes/bar</loc>")))
            .andExpect(content().string(containsString("<loc>http://ports.localhost/methodologie</loc>")))
            .andExpect(content().string(containsString("<loc>http://ports.localhost/petite-peche-cotiere</loc>")))

        // The species sold in the auctions, each with its page
        pages
            .perform(onPortsHost("/_ports/especes"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("""<a href="/especes/bar">Bar</a>""")))
            .andExpect(content().string(containsString("<th scope=\"col\" class=\"stock\">État des stocks</th>")))
            .andExpect(content().string(containsString("""data-stock="BON_ETAT"""")))
            .andExpect(content().string(containsString("Ifremer, bilan du statut des ressources halieutiques")))
            .andExpect(content().string(containsString("<th scope=\"col\">Quota France 2026</th>")))
        val speciesPage =
            pages
                .perform(onPortsHost("/_ports/especes/bar"))
                .andExpect(status().isOk)
                .andReturn()
                .response.contentAsString
        assertThat(speciesPage)
            .contains("<title>Bar : prix en criée, ports et saisons 2025 | La Pêche française</title>")
            .contains("""<link rel="canonical" href="http://ports.localhost/especes/bar" />""")
            .contains("<h3>Quel est le prix du kilo de bar en criée ?</h3>")
            .contains("""<a href="/ports/erquy">Erquy</a>""")
            .contains("\"@type\":\"FAQPage\"")
        pages.perform(onPortsHost("/_ports/especes/autres-especes")).andExpect(status().isNotFound)
        pages
            .perform(onPortsHost("/_ports/methodologie"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<h1>Méthodologie et sources</h1>")))
            .andExpect(content().string(containsString("""<h2 id="stocks">L’état des stocks</h2>""")))
            .andExpect(content().string(containsString("""<h2 id="quotas">Les TAC et les quotas</h2>""")))
        pages
            .perform(onPortsHost("/_ports/petite-peche-cotiere"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<h3>Combien d’emplois dans la petite pêche ?</h3>")))
            .andExpect(content().string(containsString("<h2>Les limites et les contreparties</h2>")))
            .andExpect(content().string(containsString("financé par la Fondation 2050 et par l’association BLOOM")))
            .andExpect(content().string(containsString("\"@type\":\"FAQPage\"")))

        pages
            .perform(onPortsHost("/_ports/mentions-legales"))
            .andExpect(status().isOk)
            .andExpect(content().string(containsString("<h2>Directeur de la publication</h2><p>Loup Theron.</p>")))
            .andExpect(content().string(containsString("Scalingo SAS, 13 rue Jacques Peirotes")))

        // The data, as CSV
        pages
            .perform(onPortsHost("/_ports/donnees/ports.csv"))
            .andExpect(content().contentTypeCompatibleWith("text/csv"))
            .andExpect(content().string(startsWith("locode,slug,name,country,latitude,longitude,vessels,")))
            .andExpect(content().string(containsString("\nFRQUY,erquy,Erquy,FR,48.633,-2.467,2,1,")))
        pages
            .perform(onPortsHost("/_ports/donnees/criees.csv"))
            .andExpect(content().string(startsWith("auction,port_locode,port_slug,year,species,")))
            .andExpect(content().string(containsString("\nErquy,FRQUY,erquy,2025,Bar,bar,")))
        pages
            .perform(onPortsHost("/_ports/llms.txt"))
            .andExpect(content().string(startsWith("# La Pêche française")))
            .andExpect(content().string(containsString("http://ports.localhost/ports/{slug}")))
            .andExpect(content().string(containsString("Combien de bateaux de pêche en France ?")))

        // How complete and fresh the data is, and its changelog
        mockMvc
            .perform(get("/v1/ports/data-quality"))
            // Other tests add vessels to the register
            .andExpect(jsonPath("$.registerVessels").isNumber)
            .andExpect(jsonPath("$.withHomePort").isNumber)
            .andExpect(jsonPath("$.share").isNumber)
            .andExpect(jsonPath("$.fromObservations").isNumber)
            .andExpect(jsonPath("$.fromPortVisits").value(0))
            .andExpect(jsonPath("$.lastUpdate").isNotEmpty)
            // FRA000900001 was imported with its main gear, a technical data of the register
            .andExpect(
                jsonPath("$.registerImportedOn").value(
                    java.time.LocalDate
                        .now()
                        .toString(),
                ),
            )
        pages
            .perform(onPortsHost("/_ports/mises-a-jour"))
            .andExpect(status().isOk)
            .andExpect(
                content().string(
                    containsString("<strong>Ventes des criées, FranceAgriMer</strong> : Ventes 2025 de 2 criées"),
                ),
            ).andExpect(content().string(containsString("Ports d’attache de 4 navires, dans 3 ports")))
            .andExpect(content().string(containsString("un port d’attache : ")))
        assertThat(portPage)
            .contains("<h3>Fiabilité des données</h3><p>2 navires y ont été vus à quai le plus souvent")
            .contains(
                """<meta property="og:image" content="http://ports.localhost/images/partage/ports/erquy.png" />""",
            )

        // The images of the pages when shared: their figures, drawn as PNG
        listOf("accueil", "ports/erquy", "especes/bar").forEach {
            val image =
                pages
                    .perform(onPortsHost("/_ports/images/partage/$it.png"))
                    .andExpect(status().isOk)
                    .andExpect(content().contentType("image/png"))
                    .andReturn()
                    .response.contentAsByteArray
            assertThat(
                image.take(4),
            ).containsExactly(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte())
        }
        pages.perform(onPortsHost("/_ports/images/partage/ports/nowhere.png")).andExpect(status().isNotFound)

        // Vessels without better source get the port of their quartier d'immatriculation, flagged as such
        mockMvc
            .perform(
                multipart("/v1/admin/vessels/import")
                    .file(
                        MockMultipartFile(
                            "file",
                            "register.csv",
                            "text/csv",
                            (
                                "CFR;Name of Vessel;Place of Registration Name\n" +
                                    "FRA000900001;KER ARMOR;ERQUY\n" +
                                    "FRA000900009;PETIT LOUP;ERQUY\n" +
                                    "FRA000900010;FAR AWAY;NOWHERE BAY"
                            ).toByteArray(),
                        ),
                    ).cookie(cookie),
            ).andExpect(status().isOk)
        mockMvc
            .perform(post("/v1/admin/ports/home-ports/from-registration").cookie(cookie))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.unmatched").value(org.hamcrest.Matchers.hasItem("NOWHERE BAY (1)")))
            .andExpect(jsonPath("$.matched").value(org.hamcrest.Matchers.hasItem("ERQUY → Erquy (FRQUY), 1")))
        mockMvc
            .perform(get("/v1/ports/FRQUY"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900009')].homePortSource").value("REGISTER"))
            // An observed home port is kept
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900001')].homePortSource").value("IMPORT"))
        mockMvc
            .perform(get("/v1/ports/data-quality"))
            .andExpect(jsonPath("$.fromRegistration").value(org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
        // Run again, it gives the same port
        mockMvc
            .perform(post("/v1/admin/ports/home-ports/from-registration").cookie(cookie))
            .andExpect(jsonPath("$.matched").value(org.hamcrest.Matchers.hasItem("ERQUY → Erquy (FRQUY), 1")))
        mockMvc.perform(post("/v1/admin/ports/home-ports/from-registration")).andExpect(status().isUnauthorized)
        pages
            .perform(onPortsHost("/_ports/methodologie"))
            .andExpect(content().string(containsString("rattachés à leur quartier maritime")))

        // A visitor says a vessel is based at another port: nothing changes before the admin approves it
        fun suggestHomePort(
            key: String,
            json: String,
            onPortsSite: Boolean = false,
        ) = mockMvc.perform(
            post("/v1/cfr/$key/home-port")
                .header("Sec-Fetch-Site", "same-origin")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json)
                .with {
                    it.apply {
                        // A client of its own: the other tests' writes count against the rate limit of 127.0.0.1
                        remoteAddr = "203.0.113.20"
                        if (onPortsSite) serverName = Site.PORTS_LOCAL_HOST
                    }
                },
        )
        mockMvc
            .perform(get("/v1/cfr/FRA000900009"))
            .andExpect(jsonPath("$.homePort.locode").value("FRQUY"))
            .andExpect(jsonPath("$.homePort.name").value("Erquy"))
            .andExpect(jsonPath("$.homePort.source").value("REGISTER"))
            .andExpect(jsonPath("$.homePort.pageUrl").value("http://ports.localhost/FRQUY"))
        suggestHomePort(
            "FRA000900009",
            """{"locode":"frcbt","comment":" Toujours à quai à Capbreton ","contributor":"A. Morvan"}""",
        ).andExpect(status().isCreated)
            .andExpect(jsonPath("$.status").value("PENDING"))
        // The same port twice, the port it already has, an unknown port or vessel
        suggestHomePort("FRA000900009", """{"locode":"FRCBT"}""").andExpect(status().isConflict)
        suggestHomePort("FRA000900009", """{"locode":"FRQUY"}""").andExpect(status().isConflict)
        suggestHomePort("FRA000900009", """{"locode":"FRZZZ"}""").andExpect(status().isNotFound)
        suggestHomePort("FRA000999999", """{"locode":"FRCBT"}""").andExpect(status().isNotFound)
        // From the ports site, for a vessel Open Vessel Photos does not know
        suggestHomePort("FRA000900002", """{"locode":"FRCBT"}""", onPortsSite = true).andExpect(status().isCreated)
        mockMvc
            .perform(get("/v1/ports/FRQUY"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900009')].homePortSource").value("REGISTER"))

        val queue =
            mockMvc
                .perform(get("/v1/admin/queue").cookie(cookie))
                .andExpect(jsonPath("$.homePorts.length()").value(2))
                .andExpect(jsonPath("$.homePorts[0].cfr").value("FRA000900009"))
                .andExpect(jsonPath("$.homePorts[0].vesselName").value("PETIT LOUP"))
                .andExpect(jsonPath("$.homePorts[0].isKnownVessel").value(true))
                .andExpect(jsonPath("$.homePorts[0].currentPort.name").value("Erquy"))
                .andExpect(jsonPath("$.homePorts[0].currentSource").value("REGISTER"))
                .andExpect(jsonPath("$.homePorts[0].suggestedPort.locode").value("FRCBT"))
                .andExpect(jsonPath("$.homePorts[0].comment").value("Toujours à quai à Capbreton"))
                .andExpect(jsonPath("$.homePorts[0].contributor").value("A. Morvan"))
                .andExpect(jsonPath("$.homePorts[1].vesselName").value("TROUZ AR MOR"))
                .andExpect(jsonPath("$.homePorts[1].isKnownVessel").value(false))
                .andReturn()
                .response.contentAsString
        val (approvedId, rejectedId) =
            Regex(""""homePorts":\[\{"id":(\d+).*?\},\{"id":(\d+)""").find(queue)!!.destructured
        mockMvc.perform(post("/v1/admin/home-ports/$approvedId/approve")).andExpect(status().isUnauthorized)
        mockMvc
            .perform(post("/v1/admin/home-ports/$approvedId/approve").cookie(cookie))
            .andExpect(status().isNoContent)
        mockMvc
            .perform(post("/v1/admin/home-ports/$rejectedId/reject").cookie(cookie))
            .andExpect(status().isNoContent)
        mockMvc
            .perform(post("/v1/admin/home-ports/$approvedId/reject").cookie(cookie))
            .andExpect(status().isConflict)
        mockMvc.perform(get("/v1/admin/queue").cookie(cookie)).andExpect(jsonPath("$.homePorts.length()").value(0))

        mockMvc
            .perform(get("/v1/ports/FRCBT"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900009')].homePortSource").value("MANUAL"))
        mockMvc
            .perform(get("/v1/ports/FRQUY"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900009')]").isEmpty)
            // Rejected: it stays where it was
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900002')].homePortSource").value("IMPORT"))
        mockMvc
            .perform(get("/v1/cfr/FRA000900009"))
            .andExpect(jsonPath("$.homePort.locode").value("FRCBT"))
            .andExpect(jsonPath("$.homePort.source").value("MANUAL"))

        // A corrected home port is kept over a new import and the place of registration
        import(
            "/v1/admin/ports/home-ports/import",
            """
            cfr,vessel_name,port_locode,port_name,port_country,observations_total,observations_at_port,share,mean_distance_km,other_ports
            FRA000900001,KER ARMOR,FRQUY,Erquy,FR,5,5,1.0,1.25,
            FRA000900009,PETIT LOUP,FRQUY,Erquy,FR,5,5,1.0,1.0,
            """.trimIndent(),
        )
        mockMvc.perform(post("/v1/admin/ports/home-ports/from-registration").cookie(cookie)).andExpect(status().isOk)
        mockMvc
            .perform(get("/v1/cfr/FRA000900009"))
            .andExpect(jsonPath("$.homePort.locode").value("FRCBT"))
            .andExpect(jsonPath("$.homePort.source").value("MANUAL"))
        pages
            .perform(onPortsHost("/_ports/mises-a-jour"))
            .andExpect(content().string(containsString("Port d’attache de PETIT LOUP corrigé : Capbreton")))

        // The port a vessel returned to most is kept over the other sources, but the corrections; a tie is left out
        import(
            "/v1/admin/ports/home-ports/port-returns/import",
            """
            cfr,port_locode,returns
            FRA000900001,FRCBT,10
            FRA000900001,FRQUY,3
            FRA000900002,FRQUY,4
            FRA000900002,FRCBT,4
            FRA000900009,FRQUY,9
            FRA000910001,FRZZQ,2
            FRA000900003,FRQUY,0
            """.trimIndent(),
        ).andExpect(jsonPath("$.read").value(7))
            .andExpect(jsonPath("$.imported").value(3))
            .andExpect(jsonPath("$.ties[0]").value("FRA000900002"))
            .andExpect(jsonPath("$.skipped").value(1))
        mockMvc
            .perform(get("/v1/ports/FRCBT"))
            // Known ports keep their name
            .andExpect(jsonPath("$.port.name").value("Capbreton"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900001')].homePortSource").value("RETURNS"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900001')].name").value("KER ARMOR"))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900001')].observationsAtPort").value(10))
            .andExpect(jsonPath("$.vessels[?(@.cfr == 'FRA000900009')].homePortSource").value("MANUAL"))
        // A later import of observations leaves them
        import(
            "/v1/admin/ports/home-ports/import",
            """
            cfr,vessel_name,port_locode,port_name,port_country,observations_total,observations_at_port
            FRA000900001,KER ARMOR,FRQUY,Erquy,FR,5,5
            """.trimIndent(),
        )
        mockMvc
            .perform(get("/v1/cfr/FRA000900001"))
            .andExpect(jsonPath("$.homePort.locode").value("FRCBT"))
            .andExpect(jsonPath("$.homePort.source").value("RETURNS"))
    }

    @Test
    fun `vessel activity Should give the fishing grounds and the latest port calls of the vessel`() {
        val cfr = "FRA000977001"
        fishingActivityRepository.saveVesselIds(cfr, listOf("gfw-id"))
        fishingActivityRepository.replaceCells(cfr, listOf(FishingCell(47.625, -4.375, 12.5)))
        fishingActivityRepository.replaceFishingEvents(
            cfr,
            listOf(
                FishingEvent(
                    47.61234,
                    -4.38765,
                    4.5,
                    Instant.parse("2026-03-12T06:00:00Z"),
                    Instant.parse("2026-03-12T10:30:00Z"),
                ),
                FishingEvent(
                    47.6,
                    -4.4,
                    2.0,
                    Instant.parse("2026-02-01T06:00:00Z"),
                    Instant.parse("2026-02-01T08:00:00Z"),
                ),
            ),
        )
        fishingActivityRepository.replacePortVisits(
            cfr,
            listOf(
                PortVisit("fra-lorient", "fra-lorient", "FRA", 47.73, -3.37, Instant.parse("2026-11-02T05:00:00Z")),
                PortVisit(
                    "fra-le-guilvinec",
                    "LE GUILVINEC",
                    "FRA",
                    47.79,
                    -4.28,
                    Instant.parse("2026-11-20T16:00:00Z"),
                    Instant.parse("2026-11-21T04:00:00Z"),
                ),
            ),
        )

        mockMvc
            .perform(get("/v1/ports/vessels/fra000977001/activity"))
            .andExpect(status().isOk)
            .andExpect(jsonPath("$.isEnabled").value(false))
            .andExpect(jsonPath("$.syncedOn").isNotEmpty)
            .andExpect(jsonPath("$.cells[0][0]").value(-4.375))
            .andExpect(jsonPath("$.cells[0][2]").value(12.5))
            // The fishing events at their precise positions, the earliest first
            .andExpect(jsonPath("$.fishingEvents.length()").value(2))
            .andExpect(jsonPath("$.fishingEvents[0].start").value("2026-02-01T06:00:00Z"))
            .andExpect(jsonPath("$.fishingEvents[1].latitude").value(47.61234))
            .andExpect(jsonPath("$.fishingEvents[1].longitude").value(-4.38765))
            .andExpect(jsonPath("$.fishingEvents[1].hours").value(4.5))
            .andExpect(jsonPath("$.fishingEvents[1].end").value("2026-03-12T10:30:00Z"))
            .andExpect(jsonPath("$.portVisits.length()").value(2))
            .andExpect(jsonPath("$.portVisits[0].portName").value("Le Guilvinec"))
            .andExpect(jsonPath("$.portVisits[0].end").isNotEmpty)
            .andExpect(jsonPath("$.portVisits[1].portName").value("Lorient"))
        // A vessel without AIS: nothing
        mockMvc
            .perform(get("/v1/ports/vessels/FRA000977002/activity"))
            .andExpect(jsonPath("$.syncedOn").doesNotExist())
            .andExpect(jsonPath("$.cells.length()").value(0))
            .andExpect(jsonPath("$.fishingEvents.length()").value(0))
            .andExpect(jsonPath("$.portVisits.length()").value(0))
    }
}
