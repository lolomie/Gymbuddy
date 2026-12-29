package de.gymos

import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class SharedUiLocaleTest {
    @Test fun pilotCanOnlyOptInExplicitlyAndNeverChangesReleasedLocales() {
        val englishSystem = listOf(Locale.US)
        assertEquals(Locale.GERMANY, gymSharedUiLocale(null, englishSystem, true))
        assertEquals(Locale.GERMANY, gymSharedUiLocale("en", englishSystem, false))
        assertEquals(Locale.UK, gymSharedUiLocale("en", englishSystem, true))
        for (tag in listOf("ar", "sv", "en-US", "system", "bad")) {
            assertEquals(Locale.GERMANY, gymSharedUiLocale(tag, englishSystem, true))
        }
        assertEquals(Locale.GERMANY, gymDisplayLocale("en", englishSystem))
        assertEquals(Locale.forLanguageTag("de-AT"), gymSharedUiLocale(null, listOf(Locale.forLanguageTag("de-AT")), true))
    }

    @Test fun numberAndDatePresentationDoesNotChangeWireOrDefaultLocale() {
        val original = Locale.getDefault()
        val de = gymSharedUiLocale(null, listOf(Locale.GERMANY), true)
        val en = gymSharedUiLocale("en", listOf(Locale.GERMANY), true)
        val date = LocalDate.of(2026, 12, 29)
        assertEquals("62,5", workoutDecimalText(62.5, de))
        assertEquals("62.5", workoutDecimalText(62.5, en))
        assertEquals(BigDecimal("62.5"), workoutDecimalInput("62,5", de))
        assertEquals(BigDecimal("62.5"), workoutDecimalInput("62.5", en))
        assertNull(workoutDecimalInput("1,000", en))
        assertNotEquals(workoutDateText(date, de), workoutDateText(date, en))
        assertEquals("2026-12-29", date.toString())
        assertEquals(original, Locale.getDefault())
        assertEquals(0, GymTab.TODAY.legacyPage)
        assertEquals(1, GymTab.TRAINING.legacyPage)
        assertEquals(2, GymTab.COACH.legacyPage)
        assertEquals(3, GymTab.PROGRESS.legacyPage)
        assertNull(GymTab.CREW.legacyPage)
        assertEquals("Arbeit", WORK)
    }
}
