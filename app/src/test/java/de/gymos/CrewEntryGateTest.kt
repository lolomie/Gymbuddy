package de.gymos

import org.junit.Assert.*
import org.junit.Test

class CrewEntryGateTest {
    @Test fun exportedActionNeedsConfirmationAndNeverSelectsOnItsOwn() {
        val gate=CrewEntryGate(true)
        assertFalse(gate.requestFromIntent("android.intent.action.MAIN"))
        assertTrue(gate.requestFromIntent("gymos.crew"))
        assertTrue(gate.pending.value); assertFalse(gate.selected.value)
        gate.confirm(false); assertFalse(gate.pending.value); assertFalse(gate.selected.value)
        gate.confirm(true); assertFalse(gate.selected.value) // stale/unrequested confirmation ignored
        gate.requestFromIntent("gymos.crew"); gate.confirm(true)
        assertTrue(gate.selected.value); assertFalse(gate.pending.value)
        gate.requestFromIntent("gymos.crew")
        assertTrue(gate.selected.value); assertFalse(gate.pending.value)
        gate.leave(); assertFalse(gate.selected.value)
        gate.openFromTab(); assertTrue(gate.selected.value); assertFalse(gate.pending.value)
    }
    @Test fun offlineBuildNeverSelectsCrewOrPrompts() {
        val gate=CrewEntryGate(false)
        assertTrue(gate.requestFromIntent("gymos.crew"))
        gate.confirm(true); gate.openFromTab()
        assertFalse(gate.pending.value); assertFalse(gate.selected.value)
    }
}
