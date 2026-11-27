package ua.outage.volyn

import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.local.LEGACY_FORM_SOURCE_SQL
import ua.outage.volyn.data.remote.OFFICIAL_FORM_SOURCE_NAME
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.domain.time.SyncSchedule
import ua.outage.volyn.domain.usecase.FormatScheduleTextUseCase

class RoomMigrationAndCopyTest {

    private val format = FormatScheduleTextUseCase()
    private val profile = AddressProfile(
        city = "Луцьк",
        street = "Лесі Українки",
        house = "24",
        queueId = "volynoblenergo:2.2",
        gpvQueueCode = "2.2",
        isExempt = false,
        verifiedAt = Instant.parse("2026-10-01T07:00:00Z"),
    )

    @Test
    fun `schema v3 declares address profile table`() {
        val schema = schema(3)
        assertTrue(schema.contains("address_profile"))
        assertTrue(schema.contains("gpvQueueCode"))
        assertTrue(schema.contains("isExempt"))
    }

    @Test
    fun `schema v3 adds official form metadata to sync meta`() {
        val schema = schema(3)
        assertTrue(schema.contains("formPublishedAt"))
        assertTrue(schema.contains("formLastMatchedAt"))
        assertTrue(schema.contains("addressStatus"))
    }

    @Test
    fun `schema v2 did not have the new columns`() {
        val schema = schema(2)
        assertFalse(schema.contains("formPublishedAt"))
        assertFalse(schema.contains("address_profile"))
    }

    @Test
    fun `address header is laconic and street line fits`() {
        assertEquals("Луцьк · Лесі Українки, 24", format.addressHeader(profile))
        assertEquals("Лесі Українки, 24", format.streetLine(profile))
        assertEquals("Черга 2.2", format.queueLabel("2.2"))
    }

    @Test
    fun `schema v4 stores named addresses and day source`() {
        val schema = schema(4)
        assertTrue(schema.contains("addresses"))
        assertTrue(schema.contains("label"))
        assertTrue(schema.contains("sortOrder"))
        assertFalse(schema.contains("address_profile"))
        assertTrue(schema.contains("\"source\""))
    }

    @Test
    fun `v4 migration recovers the form source from v3 sourceName`() {
        assertTrue(LEGACY_FORM_SOURCE_SQL.contains("SET `source` = 'FORM'"))
        assertTrue(LEGACY_FORM_SOURCE_SQL.contains("`sourceName`"))
        assertTrue(LEGACY_FORM_SOURCE_SQL.contains(OFFICIAL_FORM_SOURCE_NAME))
        assertEquals("Офіційна форма", OFFICIAL_FORM_SOURCE_NAME)
    }

    @Test
    fun `one updated line combines fetch and publication`() {
        val fetched = Instant.parse("2026-11-20T16:05:00Z") // 18:05 Kyiv
        val now = Instant.parse("2026-11-20T18:10:00Z") // 20:10 Kyiv
        assertEquals(
            "Оновлено 18:05 · графік від 20:00",
            format.updatedLine(
                fetched,
                Instant.parse("2026-11-20T18:00:00Z"),
                now,
            ),
        )
        assertEquals("Оновлено 18:05", format.updatedLine(fetched, null, now))
    }

    @Test
    fun `future or previous-day marker is never shown as a bare clock time`() {
        val fetched = Instant.parse("2026-11-20T16:05:00Z") // 18:05 Kyiv
        val now = Instant.parse("2026-11-20T20:39:00Z") // 22:39 Kyiv

        // Operator wrote a local timestamp with a UTC offset: 23:09 would be future.
        assertEquals(
            "Оновлено 18:05",
            format.updatedLine(
                fetched,
                Instant.parse("2026-11-20T21:09:00Z"),
                now,
            ),
        )
        // Yesterday's marker reused when the form page has no marker of its own.
        assertEquals(
            "Оновлено 18:05 · графік від 19.11 23:09",
            format.updatedLine(
                fetched,
                Instant.parse("2026-11-19T21:09:00Z"),
                now,
            ),
        )
    }

    @Test
    fun `new address copy has no forbidden words`() {
        val strings = listOf(
            format.addressPrompt(),
            format.addressCityHint(),
            format.addressStreetHint(),
            format.addressHouseHint(),
            format.addressCheck(),
            format.manualQueue(),
            format.addressExempt(),
            format.addressNotFound(),
            format.addressFormUnavailable(),
            format.queueLabel("2.2"),
        )
        strings.forEach { text ->
            assertFalse("ДАЛІ in $text", text.contains("ДАЛІ"))
            assertFalse("минуло in $text", text.contains("минуло", ignoreCase = true))
            assertFalse("ЗАРАЗ in $text", text.contains("ЗАРАЗ"))
            assertFalse("Київ in $text", text.contains("Київ"))
            assertTrue(text.length >= 2)
        }
    }

    @Test
    fun `sync cadence constants match the plan`() {
        assertEquals(15L, SyncSchedule.BACKGROUND_PERIOD_MINUTES)
        assertEquals(30L, SyncSchedule.FORM_PERIOD_MINUTES)
        assertEquals(5L, SyncSchedule.MANUAL_REFRESH_COOLDOWN_MINUTES)
        assertEquals(5L, SyncSchedule.RESUME_CHECK_MINUTES)
    }

    private fun schema(version: Int): String {
        val path = "ua.outage.volyn.data.local.AppDatabase/$version.json"
        val file = java.io.File("app/schemas", path).takeIf { it.exists() }
            ?: java.io.File("schemas", path)
        return file.readText()
    }
}
