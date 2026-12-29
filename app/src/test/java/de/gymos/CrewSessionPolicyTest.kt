package de.gymos

import org.junit.Assert.*
import org.junit.Test

class CrewSessionPolicyTest {
    @Test
    fun strictBearerShapeRedactionAndSevenDayBoundary() {
        val fake = "A".repeat(43)
        assertTrue(validCrewSessionToken(fake))
        assertFalse(validCrewSessionToken("short"))
        assertFalse(validCrewSessionToken("A".repeat(42) + "\n"))
        val expiry = 100L + CREW_SESSION_LIFETIME_MILLIS
        val stored = CrewStoredSession(fake, expiry)
        assertEquals(604_800_000L, CREW_SESSION_LIFETIME_MILLIS)
        assertFalse(stored.expired(expiry - 1))
        assertTrue(stored.expired(expiry))
        assertFalse(stored.toString().contains(fake))
    }
}
