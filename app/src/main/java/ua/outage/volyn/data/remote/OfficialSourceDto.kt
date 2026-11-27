package ua.outage.volyn.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Hydra collection returned by the official Volynoblenergo /options endpoint. */
@Serializable
data class HydraCollectionDto(
    @SerialName("hydra:member")
    val member: List<OfficialOptionDto> = emptyList(),
)

@Serializable
data class OfficialOptionDto(
    val option_key: String? = null,
    val value: String? = null,
    val date: String? = null,
)
