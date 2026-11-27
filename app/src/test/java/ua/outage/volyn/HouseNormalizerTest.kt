package ua.outage.volyn

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ua.outage.volyn.data.remote.HouseNormalizer

class HouseNormalizerTest {

    @Test
    fun `splits lists and normalizes cyrillic homoglyphs`() {
        val result = HouseNormalizer.normalize("24, 24а, 28 А, 20 б")
        assertEquals(setOf("24", "24A", "28A", "20Б"), result)
    }

    @Test
    fun `expands numeric ranges`() {
        assertEquals(
            setOf("17", "18", "19"),
            HouseNormalizer.normalize("17-19"),
        )
        assertEquals(
            setOf("17", "18", "19", "24A"),
            HouseNormalizer.normalize("17–19, 24а"),
        )
    }

    @Test
    fun `removes spaces and slashes inside a house number`() {
        assertEquals(setOf("28A", "20Б"), HouseNormalizer.normalize("28 А, 20/Б"))
    }

    @Test
    fun `ignores malformed ranges and empty entries`() {
        assertTrue(HouseNormalizer.normalize("19-17").isEmpty())
        assertTrue(HouseNormalizer.normalize(" , ; ").isEmpty())
    }
}
