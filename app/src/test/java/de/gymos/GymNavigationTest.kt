package de.gymos

import org.junit.Assert.*
import org.junit.Test

class GymNavigationTest {
    @Test fun crewDoesNotShiftAnyExistingLocalRoute() {
        assertEquals(listOf(GymTab.TODAY, GymTab.TRAINING, GymTab.COACH, GymTab.PROGRESS), (0..3).map { GymTab.fromLegacy(it) })
        assertEquals(listOf("Heute", "Training", "Coach", "CREW", "Fortschritt"), GymTab.available(true).map { it.label })
        assertEquals(listOf(0, 1, 2, 3), GymTab.available(false).map { it.legacyPage })
        assertNull(GymTab.CREW.legacyPage)
        assertEquals("Training", crewMomentLabel("pr"))
        assertEquals("Moment", crewMomentLabel("unknown"))
    }
}
