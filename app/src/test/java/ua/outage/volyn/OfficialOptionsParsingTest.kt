package ua.outage.volyn

import kotlinx.datetime.Instant
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.remote.HydraCollectionDto
import ua.outage.volyn.data.remote.OfficialSourceMetadata
import ua.outage.volyn.data.remote.parseOfficialPublication

class OfficialOptionsParsingTest {
    private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }

    private val realPayload = """
        {
          "@context": "/api/contexts/Options",
          "@id": "/api/options",
          "@type": "hydra:Collection",
          "hydra:member": [
            {"@id":"/api/options/7","id":7,"option_key":"successful_last_synk","value":"","date":"2025-11-14T16:30:03+00:00"},
            {"@id":"/api/options/8","id":8,"option_key":"pw_gpv_image_today","value":"/media/2026/11/GPV.png","date":"2026-11-20T20:08:36+00:00"}
          ],
          "hydra:totalItems": 2
        }
    """.trimIndent()

    @Test
    fun `official Hydra payload yields publication time and image path`() {
        val dto = json.decodeFromString<HydraCollectionDto>(realPayload)
        val option = dto.member.first { it.option_key == "pw_gpv_image_today" }
        val publishedAt = Instant.parse(option.date!!)

        assertEquals(Instant.parse("2026-11-20T20:08:36Z"), publishedAt)
        assertEquals("/media/2026/11/GPV.png", option.value)
    }

    @Test
    fun `unparseable date degrades to image path only`() {
        val dto = json.decodeFromString<HydraCollectionDto>(
            realPayload.replace("2026-11-20T20:08:36+00:00", "not-a-date"),
        )
        val option = dto.member.first { it.option_key == "pw_gpv_image_today" }
        val publishedAt = runCatching { Instant.parse(option.date!!) }.getOrNull()

        assertNull(publishedAt)
        assertEquals("/media/2026/11/GPV.png", option.value)
    }

    @Test
    fun `plain array response is also parsed`() {
        val plain = """
            [
              {"id":7,"option_key":"pw_gpv_image_today","value":"/media/2026/11/GPV.png","date":"2026-11-21T09:09:42+00:00"}
            ]
        """.trimIndent()
        val options = json.decodeFromString<List<ua.outage.volyn.data.remote.OfficialOptionDto>>(plain)
        val option = options.first { it.option_key == "pw_gpv_image_today" }

        assertEquals(Instant.parse("2026-11-21T09:09:42Z"), Instant.parse(option.date!!))
        assertEquals("/media/2026/11/GPV.png", option.value)
    }

    @Test
    fun `operator local time labelled UTC is re-read as Kyiv time`() {
        val nowMs = Instant.parse("2026-11-25T20:41:00Z").toEpochMilliseconds() // 22:41 Kyiv

        // The site meant 21:09 Kyiv but wrote "+00:00": naive parsing gives 23:09.
        assertEquals(
            Instant.parse("2026-11-25T19:09:00Z"),
            parseOfficialPublication("2026-11-25T21:09:00+00:00", nowMs),
        )
    }

    @Test
    fun `genuine UTC publication instant is kept as is`() {
        val nowMs = Instant.parse("2026-11-25T20:41:00Z").toEpochMilliseconds()

        assertEquals(
            Instant.parse("2026-11-25T20:09:00Z"),
            parseOfficialPublication("2026-11-25T20:09:00+00:00", nowMs),
        )
    }

    @Test
    fun `a marker still in the future after re-interpretation is dropped`() {
        val nowMs = Instant.parse("2026-11-25T20:41:00Z").toEpochMilliseconds()

        assertNull(parseOfficialPublication("2026-11-25T23:09:00+00:00", nowMs))
    }

    @Test
    fun `newer publication marker is detected`() {
        val older = OfficialSourceMetadata(
            Instant.parse("2026-11-20T18:00:00Z"), "/media/old.png",
        )
        val newer = OfficialSourceMetadata(
            Instant.parse("2026-11-20T20:00:00Z"), "/media/new.png",
        )

        assertTrue(newer.isNewerThan(older))
        assertFalse(older.isNewerThan(newer))
        assertFalse(newer.isNewerThan(newer))
        assertTrue(newer.isNewerThan(null))
    }

    @Test
    fun `image path alone cannot define recency`() {
        val older = OfficialSourceMetadata(null, "/media/old.png")
        val newer = OfficialSourceMetadata(null, "/media/new.png")

        // Without timestamps we must not guess which publication is newer.
        assertFalse(newer.isNewerThan(older))
        assertFalse(older.isNewerThan(newer))
    }
}
