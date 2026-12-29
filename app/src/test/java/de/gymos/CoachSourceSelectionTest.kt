package de.gymos

import org.junit.Assert.*
import org.junit.Test

class CoachSourceSelectionTest {
    private fun CoachChoice.allowed(
        current: CoachChoice = this,
        paused: Boolean = false,
        device: Boolean = false,
        beta: Boolean = true,
        owner: Boolean = true,
        reset: Boolean = false,
    ) = canSupplement(current, paused, device, beta, owner, reset)

    @Test
    fun questionCapturesRevisionAndNeverInheritsAnotherSource() {
        val old = CoachChoice(CoachSource.CLOUD_BETA, 10)
        assertTrue(old.allowed())
        assertFalse(old.allowed(current = CoachChoice(CoachSource.DEVICE, 11), device = true))
        // Even switching back to the same mode cannot resend a previously selected question.
        assertFalse(old.allowed(current = CoachChoice(CoachSource.CLOUD_BETA, 12)))
        assertFalse(CoachChoice(CoachSource.OFFLINE, 9).allowed(current = old))
    }

    @Test
    fun noImplicitFallbackAndSynchronousLocalPrivacyGate() {
        val local = CoachChoice(CoachSource.DEVICE, 1)
        val beta = CoachChoice(CoachSource.CLOUD_BETA, 2)
        val owner = CoachChoice(CoachSource.CLOUD_OWNER, 3)
        assertTrue(local.allowed(device = true, paused = true))
        assertFalse(local.allowed(device = false))
        assertFalse(beta.allowed(device = true))
        assertFalse(beta.allowed(paused = true))
        assertFalse(beta.allowed(beta = false))
        assertFalse(owner.allowed(device = true))
        assertFalse(owner.allowed(paused = true))
        assertFalse(owner.allowed(owner = false))
        assertFalse(beta.allowed(reset = true))
        assertFalse(local.allowed(device = true, reset = true))
    }
}
