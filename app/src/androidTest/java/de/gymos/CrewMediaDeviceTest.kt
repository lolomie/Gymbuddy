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
class CrewMediaDeviceTest {
    @Test
    fun missingFalseAndRevokedCapabilityNeverTransmitPhotoRequests() = runBlocking {
        val operations = mutableListOf<String>()
        var capability: Any? = null
        val client = CrewClient(this) { req ->
            val op = req.getString("op")
            operations.add(op)
            when (op) {
                "login" -> JSONObject().put("token", "synthetic-local-test-token")
                "feed" -> JSONObject().apply { capability?.let { put("mediaEnabled", it) } }
                else -> JSONObject()
            }
        }
        suspend fun completed() = withTimeout(3_000) { client.state.first { !it.busy } }
        fun photo() = JSONObject().put("kind", "snap").put("image", "synthetic-not-an-image")

        client.run("login")
        assertFalse(completed().mediaEnabled)
        assertEquals(listOf("login", "feed"), operations)
        client.run("publish", photo())
        client.run("media", JSONObject().put("post", "synthetic"))
        assertEquals(CREW_MEDIA_UNAVAILABLE, completed().error)
        assertEquals(listOf("login", "feed"), operations)

        capability = false
        client.run("feed")
        assertFalse(completed().mediaEnabled)
        client.run("publish", JSONObject().put("kind", "week").put("body", "test"))
        completed()
        assertEquals(listOf("login", "feed", "feed", "publish", "feed"), operations)

        capability = "true"
        client.run("feed")
        assertFalse(completed().mediaEnabled)
        capability = true
        client.run("feed")
        assertTrue(completed().mediaEnabled)

        // The cached feed allows the entry point, but a fresh server response revokes the grant.
        capability = false
        val before = operations.size
        client.run("publish", photo())
        val denied = completed()
        assertFalse(denied.mediaEnabled)
        assertEquals(CREW_MEDIA_UNAVAILABLE, denied.error)
        assertEquals(listOf("feed"), operations.drop(before))
        assertNull(denied.picture)
        client.run("media", JSONObject().put("post", "synthetic"))
        assertEquals(listOf("feed"), operations.drop(before))

        // The explicit opt-in path remains functional for a future approved configuration.
        capability = true
        client.run("feed")
        assertTrue(completed().mediaEnabled)
        val approvedStart = operations.size
        client.run("publish", photo())
        completed()
        assertEquals(listOf("feed", "publish", "feed"), operations.drop(approvedStart))
        client.forget()
        assertFalse(client.state.value.mediaEnabled)
        assertNull(client.state.value.picture)
    }
}
