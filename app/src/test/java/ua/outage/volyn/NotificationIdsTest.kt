package ua.outage.volyn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.worker.NotificationIds

class NotificationIdsTest {
    private val queueId = "volynoblenergo:1.1"

    @Test
    fun `alert id is unique per queue day interval and type`() {
        val pre = 1_234_567
        val powerBack = 1_234_568
        val sameMinuteAnotherDay = 1_234_569

        assertEquals(pre, NotificationIds.alert(pre))
        assertTrue(NotificationIds.alert(pre) >= 0)
        assertNotEquals(NotificationIds.alert(pre), NotificationIds.alert(powerBack))
        assertNotEquals(NotificationIds.alert(pre), NotificationIds.alert(sameMinuteAnotherDay))
    }

    @Test
    fun `schedule change id includes the year`() {
        val id2025 = NotificationIds.scheduleChange(queueId, "2025-11-21")
        val id2026 = NotificationIds.scheduleChange(queueId, "2026-11-21")

        assertEquals(id2026, NotificationIds.scheduleChange(queueId, "2026-11-21"))
        assertNotEquals(id2025, id2026)
        assertTrue(id2026 >= 0)
        assertNotEquals(id2026, NotificationIds.scheduleChange("volynoblenergo:1.2", "2026-11-21"))
    }
}
