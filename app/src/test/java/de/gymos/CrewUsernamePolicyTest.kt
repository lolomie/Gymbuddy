package de.gymos

import org.junit.Assert.*
import org.junit.Test

class CrewUsernamePolicyTest {
    @Test fun gateFailsClosedAndNoPublicFriendOperations() {
        assertFalse(crewUsernameAllowed(false, true, "register"))
        assertFalse(crewUsernameAllowed(true, false, "register"))
        assertTrue(crewUsernameAllowed(true, true, "register"))
        for (op in listOf("login_username", "recover_username", "username_claim", "discover", "friend_request", "friend_accept", "friend_decline", "friend_cancel")) {
            assertFalse(crewUsernameAllowed(false, false, op))
            assertTrue(crewUsernameAllowed(true, false, op))
        }
        assertTrue(crewPublicOperation("capabilities"))
        assertTrue(crewPublicOperation("register"))
        assertTrue(crewPublicOperation("login_username"))
        assertTrue(crewPublicOperation("recover_username"))
        assertFalse(crewPublicOperation("friend_request"))
        assertFalse(crewPublicOperation("discover"))
        assertFalse(crewPublicOperation("username_claim"))
    }
    @Test fun exactUsernameAndPasswordBounds() {
        assertTrue(validCrewUsername("gym_42"))
        assertFalse(validCrewUsername("Gym_42"))
        assertFalse(validCrewUsername("@gym"))
        assertFalse(validCrewUsername("1gym"))
        assertFalse(validCrewUsername("güym"))
        assertFalse(validCrewUsername("ab"))
        assertFalse(validCrewUsername("a".repeat(25)))
        assertFalse(validCrewPassword("a".repeat(13)))
        assertTrue(validCrewPassword("a".repeat(14)))
        assertFalse(validCrewPassword("a".repeat(129)))
    }
}
