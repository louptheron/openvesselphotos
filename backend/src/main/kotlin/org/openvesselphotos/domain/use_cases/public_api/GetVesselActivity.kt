package org.openvesselphotos.domain.use_cases.public_api

import org.openvesselphotos.config.UseCase
import org.openvesselphotos.domain.fishing_activity.FishingActivityClient
import org.openvesselphotos.domain.fishing_activity.FishingActivityRepository
import org.openvesselphotos.domain.fishing_activity.FishingCell
import org.openvesselphotos.domain.fishing_activity.FishingEvent
import org.openvesselphotos.domain.fishing_activity.PortVisit
import java.time.LocalDate

/** What a vessel did over the last 12 months, from its positions (AIS) on Global Fishing Watch */
data class VesselActivity(
    /** False without Global Fishing Watch token */
    val isEnabled: Boolean,
    /** When it was last synchronised in /admin; null when never, e.g. not found on Global Fishing Watch */
    val syncedOn: LocalDate?,
    /** Where it fished, by cell of 0.05° */
    val cells: List<FishingCell>,
    /** Where it fished, event by event at its position, the earliest first; empty until synchronised again */
    val fishingEvents: List<FishingEvent>,
    /** Its latest port calls, the latest first, with readable port names, e.g. Le Guilvinec */
    val portVisits: List<PortVisit>,
)

/**
 * The fishing grounds and latest port calls of a vessel of the ports site, by CFR, as synchronised by
 * SyncFishingActivity: empty for the vessels without AIS, most of those under 15 m.
 */
@UseCase
class GetVesselActivity(
    private val fishingActivityClient: FishingActivityClient,
    private val fishingActivityRepository: FishingActivityRepository,
) {
    fun execute(cfr: String): VesselActivity {
        val key = cfr.trim().uppercase()

        return VesselActivity(
            isEnabled = fishingActivityClient.isEnabled,
            syncedOn = fishingActivityRepository.findSyncedOn(key),
            cells = fishingActivityRepository.findVesselCells(key),
            fishingEvents = fishingActivityRepository.findVesselFishingEvents(key),
            portVisits =
                fishingActivityRepository
                    .findVesselPortVisits(key)
                    .map { it.copy(portName = portName(it.portName, it.portId)) },
        )
    }

    companion object {
        /** Words kept in lower case inside a name, e.g. Port-en-Bessin */
        private val SMALL_WORDS = setOf("de", "du", "des", "la", "le", "les", "en", "sur", "et", "l", "d")

        /**
         * A readable port name from Global Fishing Watch's, upper case (LE GUILVINEC), or from its id when it has none
         * (fra-lorient → Lorient)
         */
        fun portName(
            name: String,
            id: String,
        ): String {
            val raw = if (name == id) id.substringAfter("-").replace("-", " ") else name
            var index = 0

            return Regex("[\\p{L}\\p{N}]+").replace(raw.trim().lowercase()) { match ->
                val word = match.value
                val isFirst = index++ == 0
                if (!isFirst && word in SMALL_WORDS) word else word.replaceFirstChar { it.titlecase() }
            }
        }
    }
}
