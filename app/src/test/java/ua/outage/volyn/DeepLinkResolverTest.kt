package ua.outage.volyn

import kotlinx.datetime.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ua.outage.volyn.domain.model.AddressProfile
import ua.outage.volyn.ui.home.addressForQueue

class DeepLinkResolverTest {
    private val home = AddressProfile(
        id = "home",
        label = "Дім",
        city = "Луцьк",
        street = "Лесі Українки",
        house = "24",
        queueId = "volynoblenergo:1.1",
        gpvQueueCode = "1.1",
        isExempt = false,
        verifiedAt = Instant.parse("2026-10-01T07:00:00Z"),
    )
    private val work = home.copy(
        id = "work",
        label = "Робота",
        street = "Гагаріна",
        queueId = "volynoblenergo:2.2",
        gpvQueueCode = "2.2",
    )

    @Test
    fun `deep link picks the address that owns the queue`() {
        assertEquals(work, addressForQueue(listOf(home, work), "volynoblenergo:2.2"))
        assertEquals(home, addressForQueue(listOf(home, work), "volynoblenergo:1.1"))
    }

    @Test
    fun `unknown or null queue never replaces the active address`() {
        assertNull(addressForQueue(listOf(home, work), "volynoblenergo:5.1"))
        assertNull(addressForQueue(listOf(home, work), null))
        assertNull(addressForQueue(listOf(home, work), ""))
        assertNull(addressForQueue(emptyList(), "volynoblenergo:1.1"))
    }
}
