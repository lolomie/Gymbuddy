package de.gymos

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrewUsernameDeviceTest {
    @Test fun explicitEntryClosedGateAndRedactedRegistration() = runBlocking {
        val operations = mutableListOf<String>()
        var enabled = false
        val client = CrewClient(this, nowMillis = { 1_800_000_000_000L }) { payload ->
            val op = payload.getString("op")
            operations.add(op)
            when (op) {
                "capabilities" -> JSONObject().put("usernameAccounts", true).put("registrationEnabled", enabled)
                "register" -> JSONObject().put("token", "A".repeat(43)).put("username", "synthetic").put("recoveryCode", "TEST-ONLY")
                "feed" -> JSONObject().put("usernameAccounts", true).put("mediaEnabled", false)
                else -> error("Unexpected operation")
            }
        }
        suspend fun done() = withTimeout(3_000) { client.state.first { !it.busy } }
        assertTrue(operations.isEmpty())
        client.open(checkCapabilities = true); done()
        assertEquals(listOf("capabilities"), operations)
        client.run("register", JSONObject().put("username", "synthetic").put("password", "a".repeat(14)))
        assertEquals(listOf("capabilities"), operations)
        enabled = true
        client.open(checkCapabilities = true); done()
        var callback = JSONObject()
        client.run("register", JSONObject().put("username", "synthetic").put("password", "a".repeat(14))) { callback = it }
        assertTrue(done().connected)
        assertEquals(listOf("capabilities", "capabilities", "register", "feed"), operations)
        assertEquals("TEST-ONLY", callback.getString("recoveryCode"))
        assertFalse(callback.has("token")); assertFalse(callback.has("password"))
        assertFalse(client.state.value.mediaEnabled)
        assertEquals("TEST-ONLY", client.recoveryCode.value)
        assertFalse(client.mayLeave())
        assertFalse(client.closeView())
        assertEquals(listOf("capabilities", "capabilities", "register", "feed"), operations)
        client.acknowledgeRecovery()
        assertTrue(client.closeView())
        assertTrue(client.recoveryCode.value.isEmpty())
        assertNull(client.state.value.page)
        assertFalse(client.state.value.connected)
        assertEquals(listOf("capabilities", "capabilities", "register", "feed"), operations)
        client.open(checkCapabilities = true)
        assertTrue(done().connected)
        assertEquals(listOf("capabilities", "capabilities", "register", "feed", "feed"), operations)
        assertTrue(client.recoveryCode.value.isEmpty())
    }

    @Test fun expiredOrUnavailableRegistrationDisablesStaleCapabilityWithoutRetry() = runBlocking {
        val operations = mutableListOf<String>()
        var enabled = true
        val client = CrewClient(this, nowMillis = { 1_800_000_000_000L }) { payload ->
            val op = payload.getString("op")
            operations.add(op)
            when (op) {
                "capabilities" -> JSONObject().put("usernameAccounts", true).put("registrationEnabled", enabled)
                "register" -> throw CrewFailure(503)
                else -> error("Unexpected operation")
            }
        }
        suspend fun done() = withTimeout(3_000) { client.state.first { !it.busy } }
        client.open(checkCapabilities = true); assertTrue(done().registrationEnabled)
        client.run("register", JSONObject().put("username", "synthetic").put("password", "a".repeat(14)))
        val unavailable = done()
        assertTrue(unavailable.usernameAccounts)
        assertFalse(unavailable.registrationEnabled)
        assertTrue(unavailable.error.contains("Kontoerstellung derzeit nicht verfügbar"))
        assertEquals(listOf("capabilities", "register"), operations)
        client.run("register", JSONObject().put("username", "synthetic").put("password", "a".repeat(14)))
        assertEquals(listOf("capabilities", "register"), operations)
        enabled = false
        client.open(checkCapabilities = true)
        assertFalse(done().registrationEnabled)
        assertEquals(listOf("capabilities", "register", "capabilities"), operations)
    }
}
