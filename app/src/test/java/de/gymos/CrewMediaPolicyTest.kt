package de.gymos

import org.junit.Assert.*
import org.junit.Test

class CrewMediaPolicyTest {
    @Test
    fun onlyExplicitBooleanInConnectedFeedGrantsMedia() {
        assertTrue(crewMediaEnabled(true, true))
        assertFalse(crewMediaEnabled(false, true))
        for (invalid in listOf(null, false, "true", "false", 1, 0, "")) {
            assertFalse(crewMediaEnabled(true, invalid))
        }
    }

    @Test
    fun denyAllPhotoRequestsButPreserveTextPlanAndExportFlows() {
        assertFalse(crewOperationAllowed(false, "media", null, false))
        assertFalse(crewOperationAllowed(false, "publish", "snap", false))
        assertFalse(crewOperationAllowed(false, "publish", "card", true))
        assertFalse(crewOperationAllowed(false, "feed", null, true))
        assertTrue(crewOperationAllowed(true, "media", null, false))
        assertTrue(crewOperationAllowed(true, "publish", "snap", true))
        for (op in listOf("feed", "login", "export", "logout", "delete_account", "invite")) {
            assertTrue(op, crewOperationAllowed(false, op, null, false))
        }
        for (kind in listOf("radar", "card", "pr", "week", "challenge", "plan", "date", "push")) {
            assertTrue(kind, crewOperationAllowed(false, "publish", kind, false))
        }
    }
}
