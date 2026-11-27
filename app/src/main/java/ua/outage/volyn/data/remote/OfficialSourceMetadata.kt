package ua.outage.volyn.data.remote

import kotlinx.datetime.Instant

/** Verified publication marker from the official Volynoblenergo API. */
data class OfficialSourceMetadata(
    val publishedAt: Instant?,
    val imagePath: String?,
) {
    /**
     * True when this publication marker is newer than the one we have already matched.
     * Only the timestamp defines order; the image path is metadata/anchor, not a clock.
     */
    fun isNewerThan(other: OfficialSourceMetadata?): Boolean {
        if (publishedAt == null) return false
        return other?.publishedAt == null || publishedAt > other.publishedAt
    }
}
