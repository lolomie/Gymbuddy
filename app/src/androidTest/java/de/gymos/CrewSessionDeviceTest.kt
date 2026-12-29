package de.gymos

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CrewSessionDeviceTest {
    private class FakeVault(var session: CrewStoredSession? = null) : CrewSessionVault {
        var loads = 0
        var clears = 0
        var failClear = false
        override suspend fun load(): CrewStoredSession? { loads++; return session }
        override suspend fun save(session: CrewStoredSession) { this.session = session }
        override suspend fun clear() { clears++; if (failClear) throw IOException(); session = null }
    }

    private val synthetic = "A".repeat(43)
    private val start = 1_800_000_000_000L
    private suspend fun done(client: CrewClient) = withTimeout(3_000) { client.state.first { !it.busy } }
    private fun feed() = JSONObject().put("mediaEnabled", false)

    @Test
    fun explicitEntryOnlyAndFixedExpiryAcrossRestarts() = runBlocking {
        val calls = mutableListOf<String>()
        val vault = FakeVault()
        var now = start
        val client = CrewClient(this, vault, { now }) { req ->
            val op = req.getString("op")
            calls.add(op)
            if (op == "login") JSONObject().put("token", synthetic) else feed()
        }
        assertEquals(0, vault.loads)
        assertTrue(calls.isEmpty())
        client.open()
        assertFalse(done(client).connected)
        assertEquals(1, vault.loads)
        assertTrue(calls.isEmpty())
        var callbackReceivedToken = true
        client.run("login") { callbackReceivedToken = it.has("token") }
        assertTrue(done(client).connected)
        assertFalse(callbackReceivedToken)
        assertTrue(client.state.value.sessionSaved)
        assertEquals(start + CREW_SESSION_LIFETIME_MILLIS, vault.session!!.expiresAtMillis)
        assertEquals(listOf("login", "feed"), calls)

        val restarted = CrewClient(this, vault, { now }) { req -> calls.add(req.getString("op")); feed() }
        assertEquals(1, vault.loads)
        assertEquals(2, calls.size)
        now += 1_000L
        restarted.open()
        assertTrue(done(restarted).connected)
        assertTrue(restarted.state.value.sessionSaved)
        assertFalse(restarted.state.value.mediaEnabled)
        assertEquals(listOf("login", "feed", "feed"), calls)
        assertEquals(start + CREW_SESSION_LIFETIME_MILLIS, vault.session!!.expiresAtMillis)

        now = start + CREW_SESSION_LIFETIME_MILLIS
        val expired = CrewClient(this, vault, { now }) { req -> calls.add(req.getString("op")); feed() }
        expired.open()
        assertFalse(done(expired).connected)
        assertNull(vault.session)
        assertEquals(3, calls.size) // expired token never crosses the network
    }

    @Test
    fun authFailureClearsAndLocalLogoutDoesNotPretendServerRevoke() = runBlocking {
        val vault = FakeVault(CrewStoredSession(synthetic, start + CREW_SESSION_LIFETIME_MILLIS))
        val rejected = CrewClient(this, vault, { start }) { throw CrewFailure(401) }
        rejected.open()
        assertFalse(done(rejected).connected)
        assertFalse(rejected.state.value.localSession)
        assertNull(vault.session)

        vault.session = CrewStoredSession(synthetic, start + CREW_SESSION_LIFETIME_MILLIS)
        val calls = mutableListOf<String>()
        val online = CrewClient(this, vault, { start }) { req ->
            val op = req.getString("op")
            calls.add(op)
            if (op == "logout") throw IOException() else feed()
        }
        online.open()
        assertTrue(done(online).connected)
        online.run("logout")
        assertTrue(done(online).localSession)
        assertNotNull(vault.session) // remote logout failed; keep retry possible
        online.forget()
        assertFalse(done(online).connected)
        assertNull(vault.session)
        assertEquals(listOf("feed", "logout"), calls) // local logout sends nothing

        vault.session = CrewStoredSession(synthetic, start + CREW_SESSION_LIFETIME_MILLIS)
        val cleared = CrewClient(this, vault, { start }) { req ->
            if (req.getString("op") == "feed") feed() else JSONObject()
        }
        cleared.open()
        done(cleared)
        cleared.run("delete_account")
        assertFalse(done(cleared).connected)
        assertNull(vault.session)
    }

    @Test
    fun failedLocalDeletionCannotSilentlyRestore() = runBlocking {
        val vault = FakeVault(CrewStoredSession(synthetic, start + CREW_SESSION_LIFETIME_MILLIS))
        var calls = 0
        val client = CrewClient(this, vault, { start }) { calls++; feed() }
        client.open()
        assertTrue(done(client).connected)
        vault.failClear = true
        client.forget()
        assertTrue(done(client).localSession)
        assertFalse(client.state.value.connected)
        client.open()
        assertFalse(done(client).connected)
        assertEquals(1, calls)
        vault.failClear = false
        client.forget()
        assertFalse(done(client).localSession)
        assertNull(vault.session)
    }

    @Test
    fun keystoreRoundTripAndEndpointBindingUseNoBackupCiphertext() = runBlocking {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "test-" + UUID.randomUUID()
        val file = File(ctx.noBackupFilesDir, "crew-session-$id.v1")
        val first = AndroidCrewSessionVault(ctx, id, "https://synthetic.example/v1")
        try {
            assertNull(first.load())
            first.save(CrewStoredSession(synthetic, start + CREW_SESSION_LIFETIME_MILLIS))
            val bytes = file.readBytes()
            assertFalse(bytes.toString(Charsets.ISO_8859_1).contains(synthetic))
            assertEquals(synthetic, AndroidCrewSessionVault(ctx, id, "https://synthetic.example/v1").load()?.token)
            assertNull(AndroidCrewSessionVault(ctx, id, "https://other.example/v1").load())
            assertFalse(file.exists())
            assertNull(first.load())
        } finally { first.clear() }
    }
}
