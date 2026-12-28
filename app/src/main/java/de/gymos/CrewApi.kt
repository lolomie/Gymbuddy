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
)

internal class CrewClient(private val scope: CoroutineScope) {
    private var bearer = ""
    private val mutable = MutableStateFlow(CrewState())
    val state = mutable.asStateFlow()
    private var job: Job? = null

    private suspend fun request(body: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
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
                if (bearer.isNotEmpty()) c.setRequestProperty("Authorization", "Bearer $bearer")
                val bytes = body.toString().toByteArray()
                c.setFixedLengthStreamingMode(bytes.size)
                c.outputStream.use { it.write(bytes) }
                if (c.responseCode != 200) throw CrewFailure(c.responseCode)
                JSONObject(c.inputStream.bufferedReader().use { it.readText() })
            } finally {
                c.disconnect()
            }
        }

    fun clearPhoto() {
        mutable.update { it.copy(picture = null, expires = 0) }
    }

    fun forget() {
        job?.cancel()
        bearer = ""
        mutable.value = CrewState()
    }

    fun run(op: String, body: JSONObject = JSONObject(), ok: (JSONObject) -> Unit = {}) {
        if (mutable.value.busy) return
        mutable.update { it.copy(busy = true, error = "", picture = null, invitation = "") }
        job =
            scope.launch {
                try {
                    val result =
                        request(
                            body.put("op", op).apply { if (!has("request")) put("request", uid()) }
                        )
                    ensureActive()
                    if (op in listOf("logout", "delete_account")) {
                        bearer = ""
                        mutable.value = CrewState()
                        ok(result)
                        return@launch
                    }
                    if (op == "login") {
                        bearer = result.getString("token")
                        mutable.value = CrewState(connected = true, busy = true)
                    }
                    if (op == "media") {
                        val bitmap =
                            withContext(Dispatchers.Default) {
                                val bytes = Base64.decode(result.getString("image"), Base64.DEFAULT)
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                        mutable.update {
                            it.copy(picture = bitmap, expires = result.getLong("expires"))
                        }
                    } else if (op == "invite")
                        mutable.update { it.copy(invitation = result.getString("code")) }
                    else if (op != "export") {
                        if (op != "feed") ok(result)
                        val page =
                            if (op == "feed") result else request(JSONObject().put("op", "feed"))
                        mutable.update { it.copy(page = page) }
                    }
                    if (op == "export" || op == "feed") ok(result)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val status = (e as? CrewFailure)?.status
                    if (status == 401) bearer = ""
                    mutable.value =
                        CrewState(
                            connected = bearer.isNotEmpty(),
                            error =
                                when (status) {
                                    401 -> "Code ungültig oder Sitzung abgelaufen."
                                    403 -> "Keine Freigabe oder Inhalt abgelaufen."
                                    413,
                                    422 -> "Eingaben oder Bildgröße prüfen."
                                    429 -> "Limit erreicht. Später erneut versuchen."
                                    else ->
                                        "CREW nicht erreichbar. Dein Training läuft offline weiter."
                                },
                        )
                } finally {
                    mutable.update { it.copy(busy = false) }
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
