package de.gymos

import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.CertificateFactory
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManagerFactory

/** Only a separately compiled loopback debug APK can perform this disposable test. */
@RunWith(AndroidJUnit4::class)
class CrewHttpsContractDeviceTest {
    private class MemoryVault(initial: CrewStoredSession? = null) : CrewSessionVault {
        var value = initial
        var clears = 0
        override suspend fun load() = value
        override suspend fun save(session: CrewStoredSession) { value = session }
        override suspend fun clear() { value = null; clears++ }
    }
    @Test fun realTlsClosedPilotPrivateFriendJourney() = runBlocking {
        assertTrue(BuildConfig.DEBUG && BuildConfig.CREW_CONTRACT_TEST)
        assertEquals("https://127.0.0.1:8443/v1", BuildConfig.CREW_URL)
        assertFalse(BuildConfig.LOCAL_AI_RUNTIME)
        val ca = InstrumentationRegistry.getArguments().getString("crewTestCa") ?: error("Missing ephemeral public test CA")
        val cert = CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(Base64.decode(ca, Base64.NO_WRAP)))
        val store = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null); setCertificateEntry("fixture", cert) }
        val trust = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm()).apply { init(store) }
        val ssl = SSLContext.getInstance("TLS").apply { init(null, trust.trustManagers, null) }
        val calls = AtomicInteger()
        val factory: (java.net.URL) -> HttpsURLConnection = { url ->
            check(url.toExternalForm() == BuildConfig.CREW_URL)
            calls.incrementAndGet()
            (url.openConnection() as HttpsURLConnection).apply {
                sslSocketFactory = ssl.socketFactory // per connection only; untouched default hostname verifier
            }
        }
        fun client(v: MemoryVault = MemoryVault()) = CrewClient(this, vault = v, testHttpsConnection = factory)
        suspend fun done(c: CrewClient) = withTimeout(20_000) { c.state.first { !it.busy } }
        suspend fun refresh(c: CrewClient): CrewState { c.open(checkCapabilities = true); return done(c) }
        fun data(vararg p: Pair<String, Any>) = JSONObject().apply { p.forEach { put(it.first,it.second) } }
        fun ids(s: CrewState, key: String) = s.page?.optJSONArray(key)?.let { arr ->
            (0 until arr.length()).map { arr.getJSONObject(it).getString("id") }
        }.orEmpty()
        suspend fun login(c: CrewClient, name: String) {
            val cap = refresh(c)
            assertTrue(cap.usernameAccounts); assertFalse(cap.registrationEnabled); assertFalse(cap.mediaEnabled)
            val attemptsBefore = calls.get()
            c.run("register", data("username" to "blocked_test", "name" to "Synthetic", "password" to "Synthetic-Strong-Password!"))
            assertTrue(c.state.value.error.isNotBlank())
            assertEquals(attemptsBefore, calls.get())
            c.run("login_username", data("username" to name,"password" to "Synthetic-Strong-Password!"))
            val s=done(c); assertTrue(s.error,s.connected)
        }
        val av = MemoryVault(); val bv = MemoryVault(); val cv = MemoryVault()
        val a=client(av); val b=client(bv); val outsider=client(cv)
        login(a,"alice"); login(b,"bobby"); login(outsider,"carol")
        val mediaCalls = calls.get()
        a.run("publish", data("kind" to "snap", "body" to "Synthetic image disabled"))
        assertEquals(CREW_MEDIA_UNAVAILABLE, a.state.value.error)
        assertEquals(mediaCalls,calls.get())
        val aid=a.state.value.page!!.getString("id"); val bid=b.state.value.page!!.getString("id")
        assertNotEquals(aid,bid); assertTrue(av.value!!.token != bv.value!!.token)
        var found: JSONObject? = null
        a.run("discover",data("username" to "bobby")) { found=it.optJSONObject("person") }
        done(a); assertEquals(bid,found?.getString("id"))
        a.run("friend_request",data("username" to "bobby")); assertTrue(ids(done(a),"outgoingRequests").contains(bid))
        assertTrue(ids(refresh(b),"incomingRequests").contains(aid))
        a.run("publish",data("other" to bid,"kind" to "radar","body" to "Trainiere gerade"))
        assertEquals("Keine Freigabe oder Inhalt abgelaufen.",done(a).error)
        assertTrue(ids(refresh(b),"posts").isEmpty())
        outsider.run("friend_accept",data("other" to aid)); assertEquals("Keine Freigabe oder Inhalt abgelaufen.",done(outsider).error)
        b.run("friend_accept",data("other" to aid)); assertTrue(ids(done(b),"friends").contains(aid))
        var post: String?=null
        a.run("publish",data("other" to bid,"kind" to "radar","body" to "Trainiere gerade")) { post=it.getString("id") }
        done(a); val pid=checkNotNull(post)
        assertTrue(ids(refresh(b),"posts").contains(pid))
        assertFalse(ids(refresh(outsider),"posts").contains(pid))
        outsider.run("react",data("post" to pid,"body" to "🔥")); assertEquals("Keine Freigabe oder Inhalt abgelaufen.",done(outsider).error)
        b.run("block",data("other" to aid)); assertFalse(ids(done(b),"posts").contains(pid))
        a.run("publish",data("other" to bid,"kind" to "radar","body" to "Training abgeschlossen"))
        assertEquals("Keine Freigabe oder Inhalt abgelaufen.",done(a).error)
        // Local expiry is enforced before network; server-expired fixture passes local expiry but returns real 401.
        val before=calls.get()
        val localExpired=MemoryVault(CrewStoredSession("A".repeat(43),System.currentTimeMillis()-1000))
        assertFalse(refresh(client(localExpired)).connected); assertNull(localExpired.value); assertEquals(before,calls.get())
        val serverExpired=MemoryVault(CrewStoredSession("A".repeat(43),System.currentTimeMillis()+60_000))
        val denied=refresh(client(serverExpired))
        assertFalse(denied.connected); assertNull(serverExpired.value); assertEquals(before+1,calls.get())
        assertTrue(denied.error.contains("Sitzung abgelaufen"))
        // Logout invalidates the real server token and local vault.
        val old=cv.value!!; outsider.run("logout"); assertFalse(done(outsider).connected); assertNull(cv.value)
        val reused=MemoryVault(old); assertFalse(refresh(client(reused)).connected); assertNull(reused.value)
    }
}
