package de.gymos

import org.junit.Assert.*
import org.junit.Test

class PlanningUxTest {
    @Test fun weekdayMaskPreservesOtherDaysAndRoundTrips() {
        val monday = toggleAvailableDay(0, 0)
        val both = toggleAvailableDay(monday, 6)
        assertEquals(2, monday)
        assertEquals(130, both)
        assertEquals(monday, toggleAvailableDay(both, 6))
        assertEquals(both, toggleAvailableDay(both, -1))
        assertEquals(both, toggleAvailableDay(both, 7))
        assertEquals(7, onboardingWeekdayNames.size)
        assertEquals("Montag", onboardingWeekdayNames.first())
        assertEquals("Sonntag", onboardingWeekdayNames.last())
    }
}
