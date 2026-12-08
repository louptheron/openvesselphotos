package org.openvesselphotos.domain.use_cases.admin

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.openvesselphotos.domain.fishing_activity.FishingCell
import org.openvesselphotos.domain.fishing_activity.FishingEvent
import org.openvesselphotos.domain.fishing_activity.PortVisit
import java.time.Instant

class SyncFishingActivityUTests {
    @Test
    fun `toCells Should sum the hours of fishing by cell of 0,05 degree`() {
        val start = Instant.parse("2026-03-12T06:00:00Z")

        fun event(
            latitude: Double,
            longitude: Double,
            hours: Double,
        ) = FishingEvent(latitude, longitude, hours, start, start.plusSeconds((hours * 3600).toLong()))

        val cells =
            SyncFishingActivity.toCells(
                listOf(
                    event(47.671, -3.415, 2.0),
                    event(47.699, -3.401, 1.5),
                    event(47.71, -3.40, 4.0),
                    // Not fishing
                    event(47.67, -3.41, 0.0),
                ),
            )

        assertThat(cells).containsExactlyInAnyOrder(
            FishingCell(47.675, -3.425, 3.5),
            FishingCell(47.725, -3.375, 4.0),
        )
    }

    @Test
    fun `recentVisits Should keep the latest dated port calls, the latest first, once each`() {
        fun visit(day: Int?) =
            PortVisit(
                "fra-lorient",
                "LORIENT",
                "FRA",
                47.73,
                -3.37,
                day?.let {
                    Instant.parse("2026-01-01T00:00:00Z").plusSeconds(
                        it * 86_400L,
                    )
                },
            )

        val visits = SyncFishingActivity.recentVisits(List(15) { visit(it) } + visit(14) + visit(null))

        assertThat(visits).hasSize(SyncFishingActivity.MAX_PORT_VISITS_KEPT)
        assertThat(visits.first()).isEqualTo(visit(14))
        assertThat(visits.last()).isEqualTo(visit(5))
    }
}
