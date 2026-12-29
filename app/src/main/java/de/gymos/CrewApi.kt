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
) {
    val mediaEnabled: Boolean get() = crewMediaEnabled(connected, page?.opt("mediaEnabled"))

    fun allows(op: String, body: JSONObject): Boolean =
        crewOperationAllowed(mediaEnabled, op, body.opt("kind"), body.has("image"))
}

internal class CrewClient(
    private val scope: CoroutineScope,
    private val vault: CrewSessionVault? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val testTransport: (suspend (JSONObject) -> JSONObject)? = null,
) {
    private var session: CrewStoredSession? = null
    private var saved = false
    private var clearPending = false
    private val mutable = MutableStateFlow(CrewState())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var generation = 0L

    private suspend fun request(body: JSONObject): JSONObject {
        // Login never sends a stale credential. Check expiry even between the media preflight and send.
        val token = if (body.optString("op") == "login") null else
            (session?.takeUnless { it.expired(nowMillis()) }?.token ?: throw CrewFailure(401))
        testTransport?.let { return it(body) }
        return withContext(Dispatchers.IO) {
            val url = BuildConfig.CREW_URL
            check(url.startsWith("https://"))
            val c = URL(url).openConnection() as HttpsURLConnection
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
    fun open() {
        if (mutable.value.busy) return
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
                    mutable.value = CrewState()
                    return@launch
                }
                if (current.expired(nowMillis())) {
                    val cleared = clearStoredSession()
                    mutable.value = CrewState(localSession = !cleared, error = if (cleared) "Sitzung abgelaufen. Bitte neuen Zugangscode anfordern."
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

    private suspend fun failed(e: Exception) {
        val status = (e as? CrewFailure)?.status
        if (status == 401) {
            val cleared = clearStoredSession()
            mutable.value = CrewState(localSession = !cleared, error = if (cleared)
                "Code ungültig oder Sitzung abgelaufen."
                else "Sitzung ungültig. Bitte lokalen Zugang erneut entfernen.")
            return
        }
        mutable.value = CrewState(
            connected = mutable.value.connected && session != null,
            localSession = session != null,
            sessionSaved = saved,
            error = when (status) {
                403 -> "Keine Freigabe oder Inhalt abgelaufen."
                413, 422 -> "Eingaben oder Bildgröße prüfen."
                429 -> "Limit erreicht. Später erneut versuchen."
                else -> "CREW nicht erreichbar. Dein Training läuft offline weiter."
            },
        )
    }

    fun run(op: String, body: JSONObject = JSONObject(), ok: (JSONObject) -> Unit = {}) {
        if (mutable.value.busy) return
        // Reject media locally before serialization or network access, independently of the UI.
        if (!mutable.value.allows(op, body)) {
            mutable.update { it.copy(error = CREW_MEDIA_UNAVAILABLE, picture = null, expires = 0) }
            return
        }
        if (op != "login") {
            val current = session ?: return
            if (current.expired(nowMillis())) {
                forgetLocal("Sitzung abgelaufen. Bitte neuen Zugangscode anfordern.")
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
                if (op == "login") {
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
                    val page = request(JSONObject().put("op", "feed"))
                    ensureActive()
                    mutable.value = CrewState(connected = true, page = page, busy = true,
                        localSession = true, sessionSaved = saved,
                        error = if (vault != null && !saved) "Lokaler Zugang konnte nicht sicher gespeichert werden. Anmeldung gilt nur bis zum Schließen der App." else "")
                    ok(JSONObject()) // never expose the bearer to the UI callback
                    return@launch
                }
                if (op == "media") {
                    val bitmap = withContext(Dispatchers.Default) {
                        val bytes = Base64.decode(result.getString("image"), Base64.DEFAULT)
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                    ensureActive()
                    mutable.update { it.copy(picture = bitmap, expires = result.getLong("expires")) }
                } else if (op == "invite") {
                    mutable.update { it.copy(invitation = result.getString("code")) }
                } else if (op != "export") {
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
                if (work == generation) failed(e)
            } finally {
                if (work == generation) mutable.update { it.copy(busy = false) }
            }
        }
    }
}

internal suspend fun preparePhoto(c: Context, uri: Uri): String =
    withContext(Dispatchers.IO) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        c.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, opts) }
        require(
            opts.outWidth > 0 &&
                opts.outHeight > 0 &&
                opts.outWidth.toLong() * opts.outHeight <= 100000000
        )
        while (
            maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) > 2160
        ) opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
        opts.inJustDecodeBounds = false
        val original =
            c.contentResolver.openInputStream(uri)!!.use {
                BitmapFactory.decodeStream(it, null, opts)
            }!!
        val scale = minOf(1f, 1080f / maxOf(original.width, original.height))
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
