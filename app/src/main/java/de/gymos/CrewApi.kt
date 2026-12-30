package de.gymos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.json.JSONObject

// Only explicit requests cross this boundary. No access to Room or the training ViewModel.
internal class CrewFailure(val status: Int) : Exception()

internal val crewAccountOps = setOf("register", "login_username", "recover_username")
internal fun crewPublicOperation(op: String): Boolean = op == "login" || op == "capabilities" || op in crewAccountOps
internal fun validCrewUsername(value: String): Boolean = Regex("[a-z][a-z0-9_]{2,23}").matches(value)
internal fun validCrewPassword(value: String): Boolean = value.length in 14..128
internal fun crewUsernameAllowed(accounts: Boolean, registration: Boolean, op: String): Boolean = when (op) {
    "register" -> accounts && registration
    "login_username", "recover_username", "username_claim", "discover", "friend_request", "friend_accept", "friend_decline", "friend_cancel" -> accounts
    else -> true
}

internal const val CREW_MEDIA_UNAVAILABLE = "Fotos für die Online-Testversion noch nicht freigegeben."

// Only a genuine JSON boolean in an authenticated feed grants the capability.
// Strings, numbers, missing values, old API versions and disconnected sessions deny by default.
internal fun crewMediaEnabled(connected: Boolean, capability: Any?): Boolean =
    connected && capability == true

internal fun crewRequiresMedia(op: String, kind: Any?, hasImage: Boolean): Boolean =
    op == "media" || (op == "publish" && kind == "snap") || hasImage

internal fun crewOperationAllowed(
    mediaEnabled: Boolean,
    op: String,
    kind: Any?,
    hasImage: Boolean,
): Boolean = mediaEnabled || !crewRequiresMedia(op, kind, hasImage)

internal fun JSONObject.list(name: String): List<JSONObject> {
    val a = optJSONArray(name) ?: return emptyList()
    return List(a.length()) { a.getJSONObject(it) }
}

internal data class CrewState(
    val connected: Boolean = false,
    val page: JSONObject? = null,
    val busy: Boolean = false,
    val error: String = "",
    val invitation: String = "",
    val picture: Bitmap? = null,
    val expires: Long = 0,
    val localSession: Boolean = false,
    val sessionSaved: Boolean = false,
    val capabilities: JSONObject? = null,
) {
    val usernameAccounts: Boolean get() = (if (connected) page else capabilities)?.opt("usernameAccounts") == true
    val registrationEnabled: Boolean get() = !connected && usernameAccounts && capabilities?.opt("registrationEnabled") == true
    val mediaEnabled: Boolean get() = crewMediaEnabled(connected, page?.opt("mediaEnabled"))

    fun allows(op: String, body: JSONObject): Boolean =
        crewOperationAllowed(mediaEnabled, op, body.opt("kind"), body.has("image")) &&
            crewUsernameAllowed(usernameAccounts, registrationEnabled, op)
}

internal class CrewClient(
    private val scope: CoroutineScope,
    private val vault: CrewSessionVault? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val testHttpsConnection: ((URL) -> HttpsURLConnection)? = null,
    private val testTransport: (suspend (JSONObject) -> JSONObject)? = null,
) {
    private var session: CrewStoredSession? = null
    private var saved = false
    private var clearPending = false
    private val mutable = MutableStateFlow(CrewState())
    val state = mutable.asStateFlow()
    // One-time recovery code only in memory, separate from feed state or Bundle/persistent vault.
    private val pendingRecovery = MutableStateFlow("")
    val recoveryCode = pendingRecovery.asStateFlow()
    fun acknowledgeRecovery() { pendingRecovery.value = "" }
    fun mayLeave() = !mutable.value.busy && pendingRecovery.value.isBlank()
    fun closeView(): Boolean {
        if (!mayLeave()) return false
        // Explicit navigation away: discard transient feed/preview but retain the authenticated session.
        mutable.value = CrewState(localSession = session != null, sessionSaved = saved)
        return true
    }
    private var job: Job? = null
    private var generation = 0L

    private suspend fun request(body: JSONObject): JSONObject {
        // Login never sends a stale credential. Check expiry even between the media preflight and send.
        val token = if (crewPublicOperation(body.optString("op"))) null else
            (session?.takeUnless { it.expired(nowMillis()) }?.token ?: throw CrewFailure(401))
        testTransport?.let { return it(body) }
        return withContext(Dispatchers.IO) {
            val url = BuildConfig.CREW_URL
            check(url.startsWith("https://"))
            val endpoint = URL(url)
            val c = if (testHttpsConnection != null) {
                check(BuildConfig.DEBUG && BuildConfig.CREW_CONTRACT_TEST &&
                    url == "https://127.0.0.1:8443/v1")
                testHttpsConnection.invoke(endpoint)
            } else endpoint.openConnection() as HttpsURLConnection
            try {
                c.instanceFollowRedirects = false
                c.connectTimeout = 10000
                c.readTimeout = 16000
                c.doOutput = true
                c.useCaches = false
                c.requestMethod = "POST"
                c.setRequestProperty("Content-Type", "application/json")
                token?.let { c.setRequestProperty("Authorization", "Bearer $it") }
                val bytes = body.toString().toByteArray()
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                if (c.responseCode != 200) throw CrewFailure(c.responseCode)
                JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            } finally {
                c.disconnect()
            }
        }
    }

    fun clearPhoto() {
        mutable.update { it.copy(picture = null, expires = 0) }
    }

    // Called only when the user explicitly enters CREW (or taps retry), never at app startup.
    // A saved bearer does not establish a connection or grant media access until the server verifies it.
    fun open(checkCapabilities: Boolean = false) {
        if (mutable.value.busy || pendingRecovery.value.isNotBlank()) return
        if (clearPending) {
            mutable.value = CrewState(localSession = true,
                error = "Lokaler Zugang konnte nicht vollständig entfernt werden. Bitte erneut lokal abmelden.")
            return
        }
        val work = ++generation
        mutable.value = CrewState(busy = true, localSession = session != null, sessionSaved = saved)
        job = scope.launch {
            try {
                if (session == null) {
                    val restored = vault?.load()
                    ensureActive()
                    session = restored
                    saved = restored != null
                }
                val current = session
                if (current == null) {
                    val caps = if (checkCapabilities) runCatching { request(JSONObject().put("op", "capabilities")) }.getOrNull() else null
                    ensureActive()
                    mutable.value = CrewState(capabilities = caps)
                    return@launch
                }
                if (current.expired(nowMillis())) {
                    val cleared = clearStoredSession()
                    mutable.value = CrewState(localSession = !cleared, error = if (cleared) "Sitzung abgelaufen. Bitte erneut anmelden."
                        else "Sitzung abgelaufen. Lokaler Zugang konnte nicht vollständig entfernt werden.")
                    return@launch
                }
                mutable.update { it.copy(localSession = true, sessionSaved = saved) }
                val page = request(JSONObject().put("op", "feed"))
                ensureActive()
                mutable.value = CrewState(connected = true, page = page, busy = true,
                    localSession = true, sessionSaved = saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (work == generation) failed(e)
            } finally {
                if (work == generation) mutable.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun clearStoredSession(): Boolean {
        session = null
        saved = false
        // The user should not be told local logout succeeded before encrypted token and key are removed.
        val cleared = withContext(NonCancellable) { runCatching { vault?.clear() }.isSuccess }
        clearPending = !cleared
        return cleared
    }

    fun forget(done: () -> Unit = {}) = forgetLocal("", done)

    private fun forgetLocal(message: String, done: () -> Unit = {}) {
        val previous = job
        val work = ++generation
        previous?.cancel()
        session = null
        saved = false
        clearPending = true
        pendingRecovery.value = ""
        mutable.value = CrewState(busy = true)
        job = scope.launch {
            try {
                previous?.join()
                if (clearStoredSession()) {
                    if (work == generation) {
                        mutable.value = CrewState(error = message)
                        done()
                    }
                } else if (work == generation) {
                    // Keep the retry visible; never silently reload a credential that local logout failed to remove.
                    mutable.value = CrewState(localSession = true,
                        error = "Lokaler Zugang konnte nicht vollständig entfernt werden. Bitte erneut lokal abmelden.")
                }
            } finally {
                if (work == generation) mutable.update { it.copy(busy = false) }
            }
        }
    }

    private suspend fun failed(e: Exception, op: String? = null) {
        val status = (e as? CrewFailure)?.status
        if (op == "register" && status == 503 && session == null && !mutable.value.localSession) {
            val caps = (mutable.value.capabilities?.let { JSONObject(it.toString()) } ?: JSONObject()).put("registrationEnabled", false)
            mutable.update { it.copy(capabilities = caps, error = "Kontoerstellung derzeit nicht verfügbar. Bitte prüfe die Freigabe erneut.") }
            return
        }
        if (status == 401 && session == null && !mutable.value.localSession) {
            mutable.update { it.copy(error = "Anmeldedaten ungültig.") }
            return
        }
        if (status == 401) {
            val cleared = clearStoredSession()
            mutable.value = CrewState(localSession = !cleared, error = if (cleared)
                "Anmeldung ungültig oder Sitzung abgelaufen."
                else "Sitzung ungültig. Bitte lokalen Zugang erneut entfernen.")
            return
        }
        mutable.value = CrewState(
            connected = mutable.value.connected && session != null,
            localSession = session != null,
            sessionSaved = saved,
            capabilities = mutable.value.capabilities,
            error = when (status) {
                403 -> "Keine Freigabe oder Inhalt abgelaufen."
                409 -> "Benutzername nicht verfügbar oder Anfrage bereits vorhanden."
                413, 422 -> "Eingaben oder Bildgröße prüfen."
                429 -> "Limit erreicht. Später erneut versuchen."
                else -> "CREW nicht erreichbar. Dein Training läuft offline weiter."
            },
        )
    }

    fun run(op: String, body: JSONObject = JSONObject(), ok: (JSONObject) -> Unit = {}) {
        if (mutable.value.busy || pendingRecovery.value.isNotBlank()) return
        // Reject media locally before serialization or network access, independently of the UI.
        if (!mutable.value.allows(op, body)) {
            mutable.update { it.copy(error = if (crewRequiresMedia(op, body.opt("kind"), body.has("image"))) CREW_MEDIA_UNAVAILABLE else "Diese CREW-Funktion ist noch nicht freigegeben.", picture = null, expires = 0) }
            return
        }
        if (op != "login" && op !in crewAccountOps) {
            val current = session ?: return
            if (current.expired(nowMillis())) {
                forgetLocal("Sitzung abgelaufen. Bitte erneut anmelden.")
                return
            }
            if (!mutable.value.connected) return
        } else if (session != null || mutable.value.localSession) return
        // Snapshot the permitted request so callers cannot mutate its payload while it is queued.
        val payload = JSONObject(body.toString()).put("op", op).apply {
            if (!has("request")) put("request", uid())
        }
        val started = nowMillis()
        val work = ++generation
        mutable.update { it.copy(busy = true, error = "", picture = null, invitation = "") }
        job = scope.launch {
            try {
                ensureActive()
                if (crewRequiresMedia(op, payload.opt("kind"), payload.has("image"))) {
                    val fresh = request(JSONObject().put("op", "feed"))
                    ensureActive()
                    mutable.update { it.copy(page = fresh) }
                }
                if (!mutable.value.allows(op, payload)) {
                    mutable.update { it.copy(error = CREW_MEDIA_UNAVAILABLE, picture = null, expires = 0) }
                    return@launch
                }
                val result = request(payload)
                ensureActive()
                if (op == "logout" || op == "delete_account") {
                    val cleared = clearStoredSession()
                    ensureActive()
                    mutable.value = CrewState(localSession = !cleared, error = if (cleared) "" else
                        "Serverzugang beendet; lokalen Zugang bitte erneut entfernen.")
                    if (cleared) ok(result)
                    return@launch
                }
                if (op == "login" || op in crewAccountOps) {
                    val token = result.getString("token")
                    require(validCrewSessionToken(token) || (vault == null && testTransport != null))
                    val current = CrewStoredSession(token, started + CREW_SESSION_LIFETIME_MILLIS)
                    session = current
                    saved = if (vault == null) false else try {
                        vault.save(current)
                        true
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        // Remove potentially incomplete writes before using memory-only access.
                        withContext(NonCancellable) { runCatching { vault?.clear() } }
                        false
                    }
                    ensureActive()
                    mutable.update { it.copy(localSession = true, sessionSaved = saved) }
                    val safeResult = JSONObject().apply {
                        if (result.has("recoveryCode")) put("recoveryCode", result.getString("recoveryCode"))
                        if (result.has("username")) put("username", result.getString("username"))
                    }
                    pendingRecovery.value = safeResult.optString("recoveryCode").take(128)
                    ok(safeResult) // never give password or bearer to UI callback
                    val page = request(JSONObject().put("op", "feed"))
                    ensureActive()
                    mutable.value = CrewState(connected = true, page = page, busy = true,
                        localSession = true, sessionSaved = saved,
                        error = if (vault != null && !saved) "Lokaler Zugang konnte nicht sicher gespeichert werden. Anmeldung gilt nur bis zum Schließen der App." else "")
                    return@launch
                }
                if (op == "media") {
                    val bitmap = withContext(Dispatchers.Default) {
                        decodeCrewPreview(result.getString("image")) ?: throw CrewFailure(422)
                    }
                    ensureActive()
                    mutable.update { it.copy(picture = bitmap, expires = result.getLong("expires")) }
                } else if (op == "discover") {
                    ok(result)
                } else if (op == "invite") {
                    mutable.update { it.copy(invitation = result.getString("code")) }
                } else if (op != "export") {
                    if (op == "username_claim") pendingRecovery.value = result.optString("recoveryCode").take(128)
                    if (op != "feed") ok(result)
                    val page = if (op == "feed") result else request(JSONObject().put("op", "feed"))
                    ensureActive()
                    mutable.update {
                        val next = it.copy(page = page)
                        if (next.mediaEnabled) next else next.copy(picture = null, expires = 0)
                    }
                }
                if (op == "export" || op == "feed") ok(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (work == generation) failed(e, op)
            } finally {
                if (work == generation) mutable.update { it.copy(busy = false) }
            }
        }
    }
}

/** Validate compressed length AND dimensions before allocating any preview pixels. */
internal fun decodeCrewPreview(encoded: String, compact: Boolean = false): Bitmap? {
    if (encoded.isBlank() || encoded.length > 400_000) return null
    return try {
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        if (bytes.isEmpty() || bytes.size > 300_000) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..1080 || bounds.outHeight !in 1..1080) return null
        val options = BitmapFactory.Options().apply { inSampleSize = if (compact) 2 else 1 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    } catch (_: Exception) { null }
}

private fun compactCrewPhotos(context: Context): Boolean = runCatching {
    val manager = context.getSystemService(android.app.ActivityManager::class.java) ?: return@runCatching true
    val info = android.app.ActivityManager.MemoryInfo()
    manager.getMemoryInfo(info)
    manager.isLowRamDevice || info.totalMem < 3L * 1024 * 1024 * 1024
}.getOrDefault(true)

internal suspend fun preparePhoto(c: Context, uri: Uri): String =
    withContext(Dispatchers.IO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
        require(
            opts.outWidth > 0 &&
                opts.outHeight > 0 &&
                opts.outWidth.toLong() * opts.outHeight <= 100000000
        )
        val compact = compactCrewPhotos(c)
        val maxDecode = if (compact) 1080 else 2160
        val maxOutput = if (compact) 720f else 1080f
        while (
            maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > maxDecode
        ) opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        opts.inJustDecodeBounds = false
        val original =
            c.contentResolver.openInputStream(uri)!!.use {
                BitmapFactory.decodeStream(it, null, opts)
            }!!
        val scale = minOf(1f, maxOutput / maxOf(original.width, original.height))
        val scaled =
            original.scale(
                (scale * original.width).toInt().coerceAtLeast(1),
                (scale * original.height).toInt().coerceAtLeast(1),
                true,
            )
        val orientation =
            runCatching {
                    c.contentResolver.openInputStream(uri)!!.use {
                        ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, 1)
                    }
                }
                .getOrDefault(1)
        val matrix =
            Matrix().apply {
                when (orientation) {
                    2 -> setScale(-1f, 1f)
                    3 -> setRotate(180f)
                    4 -> setScale(1f, -1f)
                    5,
                    7 -> {
                        setRotate(if (orientation == 5) 90f else -90f)
                        postScale(-1f, 1f)
                    }
                    6 -> setRotate(90f)
                    8 -> setRotate(-90f)
                }
            }
        val bitmap = Bitmap.createBitmap(scaled, 0, 0, scaled.width, scaled.height, matrix, true)
        val out = ByteArrayOutputStream()
        for (quality in listOf(85, 75, 60, 45)) {
            out.reset()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out))
            if (out.size() <= 200000) break
        }
        require(out.size() <= 300000)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
