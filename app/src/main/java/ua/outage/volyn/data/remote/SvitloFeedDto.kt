package ua.outage.volyn.data.remote

import kotlinx.serialization.Serializable

/** Live payload shape from the public svitlo.live JSON proxy (verified 20.11.2026). */
@Serializable
data class SvitloFeedDto(
    val date_today: String? = null,
    val date_tomorrow: String? = null,
    val regions: List<SvitloRegionDto> = emptyList(),
)

@Serializable
data class SvitloRegionDto(
    val cpu: String = "",
    val name_ua: String? = null,
    /** queue code -> ISO date -> "HH:MM" slot -> 1 (power on) / 2 (outage). */
    /** Null for occupied/unsupported regions in the live payload — must be nullable. */
    val schedule: Map<String, Map<String, Map<String, Int>>>? = null,
)
