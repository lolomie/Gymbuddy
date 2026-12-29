package de.gymos

import org.junit.Assert.*
import org.junit.Test

class DesignSemanticsTest {
    @Test
    fun mixReusesCurrentReadingPersonaAndDoesNotReroll() {
        assertEquals("Beast", visualCoachPersona("Mix", "2026-12-29:0.1.5"))
        assertEquals("Strategist", visualCoachPersona("Mix", "session:1.0.2"))
        assertEquals("Mentor", visualCoachPersona("Mix", "session:2.0.0"))
        assertEquals("Mentor", visualCoachPersona("Mix", "invalid"))
        assertEquals("Beast", visualCoachPersona("Beast", "session:2.0.0"))
        assertEquals("Strategist", visualCoachPersona("Strategist", "session:0.0.0"))
    }

    @Test
    fun weekDaySemanticsDoNotDependOnColor() {
        assertEquals("Heute, Abgeschlossen, Geplant", weekDayStatus(true, true, true))
        assertEquals("Abgeschlossen", weekDayStatus(true, false, false))
        assertEquals("Geplant", weekDayStatus(false, true, false))
        assertEquals("Heute, Kein Training geplant", weekDayStatus(false, false, true))
    }

    @Test
    fun crewPhotoDefaultAndConsentAreFailClosed() {
        assertEquals("Foto", crewDefaultMoment(true))
        assertEquals("Ziel", crewDefaultMoment(false))
        assertTrue(crewMomentReady("Ziel", false, false, false, "Noch offen", false))
        assertFalse(crewMomentReady("Foto", false, true, true, "", false))
        assertFalse(crewMomentReady("Foto", true, false, true, "", false))
        assertFalse(crewMomentReady("Foto", true, true, false, "", false))
        assertFalse(crewMomentReady("Foto", true, true, true, "", true))
        assertTrue(crewMomentReady("Foto", true, true, true, "", false))
        assertNull(crewPhotoConsent("Foto", true, false, true))
        assertNull(crewPhotoConsent("Foto", false, true, true))
        assertNull(crewPhotoConsent("Foto", true, true, false))
        assertNull(crewPhotoConsent("Ziel", true, true, true))
        assertEquals("crew-photo-v1", crewPhotoConsent("Foto", true, true, true))
    }
}
