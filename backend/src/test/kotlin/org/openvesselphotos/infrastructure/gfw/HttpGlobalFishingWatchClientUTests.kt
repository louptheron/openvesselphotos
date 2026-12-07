package org.openvesselphotos.infrastructure.gfw

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.openvesselphotos.domain.fishing_activity.PortVisit
import tools.jackson.databind.json.JsonMapper
import java.time.Instant

class HttpGlobalFishingWatchClientUTests {
    private val jsonMapper = JsonMapper.builder().build()

    @Test
    fun `toPortVisit Should read the start anchorage and the dates of a port visit`() {
        val entry =
            jsonMapper.readTree(
                """
                {"start": "2026-11-20T16:02:00.000Z", "end": "2026-11-21T04:30:00.000Z",
                 "port_visit": {"startAnchorage": {"id": "fra-le-guilvinec", "name": "LE GUILVINEC", "flag": "FRA",
                 "lat": 47.79, "lon": -4.28}}}
                """.trimIndent(),
            )

        assertThat(HttpGlobalFishingWatchClient.toPortVisit(entry)).isEqualTo(
            PortVisit(
                "fra-le-guilvinec",
                "LE GUILVINEC",
                "FRA",
                47.79,
                -4.28,
                Instant.parse("2026-11-20T16:02:00Z"),
                Instant.parse("2026-11-21T04:30:00Z"),
            ),
        )
    }

    @Test
    fun `toPortVisit Should take the id for a port without name, and no end for a vessel still at port`() {
        val entry =
            jsonMapper.readTree(
                """
                {"start": "2026-12-05T08:00:00Z", "end": null,
                 "port_visit": {"startAnchorage": {"id": "fra-lorient", "name": null, "lat": 47.73, "lon": -3.37}}}
                """.trimIndent(),
            )

        val visit = HttpGlobalFishingWatchClient.toPortVisit(entry)

        assertThat(visit?.portName).isEqualTo("fra-lorient")
        assertThat(visit?.portFlag).isNull()
        assertThat(visit?.end).isNull()
        assertThat(visit?.start).isEqualTo(Instant.parse("2026-12-05T08:00:00Z"))
    }

    @Test
    fun `toPortVisit Should skip a visit without anchorage`() {
        assertThat(HttpGlobalFishingWatchClient.toPortVisit(jsonMapper.readTree("""{"port_visit": {}}"""))).isNull()
    }
}
