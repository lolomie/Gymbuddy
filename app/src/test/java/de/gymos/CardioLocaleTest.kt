package de.gymos

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class CardioLocaleTest {
    @Test fun exactDecimalAndDatePresentationPreserveCanonicalValues() {
        val original = Locale.getDefault()
        val date = LocalDate.of(2026, 12, 29)
        assertEquals("1,234", cardioKm(1234))
        assertEquals("1,234", cardioDisplayKm(1234, Locale.GERMANY))
        assertEquals("1.234", cardioDisplayKm(1234, Locale.UK))
        assertEquals("0.001", cardioDisplayKm(1, Locale.UK))
        assertEquals("1000.001", cardioDisplayKm(1_000_001, Locale.UK)) // summary may exceed entry maximum
        assertEquals(1234, cardioMeters("1.234")); assertEquals(1234, cardioMeters("1,234"))
        assertNull(cardioMeters("1,2345")); assertNull(cardioMeters("1000.001"))
        assertEquals("29.12.2026", cardioDisplayDate(date, Locale.GERMANY))
        assertEquals(workoutDateText(date, Locale.UK), cardioDisplayDate(date, Locale.UK))
        assertNotEquals(cardioDisplayDate(date, Locale.GERMANY), cardioDisplayDate(date, Locale.UK))
        assertEquals("2026-12-29", date.toString())
        assertEquals(original, Locale.getDefault())
        assertEquals("row", CardioModality.ROW.key)
        assertEquals("Rudern", CardioModality.ROW.label)
        assertEquals(listOf("walk", "run", "cycle", "elliptical", "row", "swim", "stairs", "other"), CardioModality.entries.map { it.key })
    }
}
