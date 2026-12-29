package de.gymos
import org.junit.Assert.*
import org.junit.Test
class CardioViewFormattingTest {
    @Test fun distanceInputIsExactAndUnknownIsNotZero() {
        assertEquals(1, cardioMeters("0,001")); assertEquals(1234, cardioMeters("1,234"))
        assertEquals(1234, cardioMeters("1.234")); assertEquals(1_000_000, cardioMeters("1000"))
        for (invalid in listOf("", "0", "-1", "1,2345", "1000,001", "NaN", "1e3", "1.000,25")) assertNull(cardioMeters(invalid))
        assertEquals("1,234", cardioKm(1234)); assertEquals("15", cardioKm(15_000))
    }
}
