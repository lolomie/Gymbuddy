package de.gymos

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.PowerManager
import android.os.StatFs
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private const val DEVICE_AI_SERVICE = "de.gymos.deviceai.LocalAiService"
private const val GENERATE = 100
private const val CANCEL = 101
private const val RESULT = 102

/** Same application, dedicated local AI process; API 26/27 use the process table. */
internal fun isLocalAiProcess(context: Context): Boolean {
    if (!BuildConfig.LOCAL_AI_RUNTIME) return false
    val processName = if (Build.VERSION.SDK_INT >= 28) Application.getProcessName()
    else context.getSystemService(ActivityManager::class.java)?.runningAppProcesses
        ?.firstOrNull { it.pid == Process.myPid() }?.processName
    val resolved = processName ?: runCatching { File("/proc/self/cmdline").readText().substringBefore('\u0000') }.getOrNull()
    return resolved == "${context.packageName}:localai"
}

internal data class DeviceCoachState(
    val runtimeAvailable: Boolean,
    val supportedDevice: Boolean,
    val installed: Boolean,
    val enabled: Boolean,
    val progress: Float? = null,
    val generating: Boolean = false,
    val message: String? = null,
) {
    val busy get() = progress != null || generating
}

/** Model installation and generation share a lock. All stored bytes are public model data. */
internal class DeviceCoach private constructor(private val context: Context) {
    private val lock = Mutex()
    private val prefs = context.getSharedPreferences("device_coach_v1", Context.MODE_PRIVATE)
    private val directory = File(context.noBackupFilesDir, DeviceCoachArtifact.DIRECTORY)
    private val model = File(directory, DeviceCoachArtifact.STORE_NAME)
    private val activity = context.getSystemService(ActivityManager::class.java)
    @Suppress("DEPRECATION")
    private val runtime = BuildConfig.LOCAL_AI_RUNTIME && runCatching {
        context.packageManager.getServiceInfo(ComponentName(context.packageName, DEVICE_AI_SERVICE), 0)
    }.isSuccess
    private val modelInstalled get() = model.isFile && model.length() == DeviceCoachArtifact.BYTES &&
        prefs.getString("verified", null) == DeviceCoachArtifact.SHA256
    private val _state = MutableStateFlow(DeviceCoachState(runtime, supported(), modelInstalled,
        runtime && supported() && modelInstalled && prefs.getBoolean("enabled", false)))
    val state = _state.asStateFlow()

    private fun supported(): Boolean {
        if (!runtime || activity == null || activity.isLowRamDevice || !Process.is64Bit() ||
            !Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")) return false
        val info = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(info)
        return DeviceCoachTiers.support(
            DeviceCoachTier.STANDARD, runtime, true, activity.isLowRamDevice, info.totalMem,
        )
    }

    private fun enoughResources(): Boolean {
        val manager = activity ?: return false
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        val thermalSevere = Build.VERSION.SDK_INT >= 29 &&
            runCatching {
                val power = context.getSystemService(PowerManager::class.java) ?: return false
                power.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
            }.getOrDefault(true)
        return DeviceCoachTiers.canGenerate(
            DeviceCoachTier.STANDARD, _state.value.enabled, supported(), modelInstalled,
            info.lowMemory, info.availMem, thermalSevere,
        )
    }

    fun setEnabled(enabled: Boolean) {
        val old = _state.value
        if (enabled && (old.busy || !old.runtimeAvailable || !old.supportedDevice || !old.installed)) return
        prefs.edit().putBoolean("enabled", enabled).apply()
        _state.value = old.copy(enabled = enabled, message = null)
    }

    suspend fun importModel(uri: Uri) {
        if (!runtime || !supported() || !lock.tryLock()) return
        try {
            _state.value = _state.value.copy(progress = 0f, message = null)
            withContext(Dispatchers.IO) {
                check(directory.isDirectory || directory.mkdirs())
                val tmp = File(directory, "import.part")
                tmp.delete()
                // Leave room for the previous validated file and a complete temporary import.
                if (StatFs(directory.path).availableBytes < DeviceCoachArtifact.BYTES + DeviceCoachArtifact.STORAGE_RESERVE)
                    throw DeviceCoachStorageException()
                try {
                    val coroutine = currentCoroutineContext()
                    val input = context.contentResolver.openInputStream(uri) ?: error("No input")
                    var lastPercent = -1
                    input.use { source ->
                        FileOutputStream(tmp).use { output ->
                            copyVerifiedModel(source, output, DeviceCoachArtifact.BYTES, DeviceCoachArtifact.SHA256,
                                progress = { total ->
                                    val percent = (total * 100 / DeviceCoachArtifact.BYTES).toInt()
                                    if (percent != lastPercent) {
                                        lastPercent = percent
                                        _state.value = _state.value.copy(progress = percent / 100f)
                                    }
                                }, checkCancelled = { coroutine.ensureActive() })
                            output.fd.sync()
                        }
                    }
                    coroutine.ensureActive()
                    // Same app-private filesystem. A partial model is never exposed to the engine.
                    Files.move(tmp.toPath(), model.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
                    prefs.edit().putString("verified", DeviceCoachArtifact.SHA256).putBoolean("enabled", false).apply()
                } finally { tmp.delete() }
            }
            _state.value = _state.value.copy(installed = true, enabled = false, message = "Modell geprüft. Du kannst die Geräte-KI jetzt aktivieren.")
        } catch (e: CancellationException) {
            _state.value = _state.value.copy(installed = modelInstalled, enabled = modelInstalled && prefs.getBoolean("enabled", false), message = "Import abgebrochen.")
            throw e
        } catch (_: DeviceCoachStorageException) {
            _state.value = _state.value.copy(message = "Nicht genug freier Speicher für das Modell.")
        } catch (_: Exception) {
            _state.value = _state.value.copy(installed = modelInstalled, enabled = modelInstalled && prefs.getBoolean("enabled", false), message = "Modell konnte nicht geprüft oder importiert werden.")
        } finally {
            _state.value = _state.value.copy(progress = null)
            lock.unlock()
        }
    }

    suspend fun removeModel(): Boolean {
        // Disable immediately, then wait for the in-flight model operation rather than
        // silently skipping deletion during a full data reset.
        setEnabled(false)
        return lock.withLock {
            prefs.edit().remove("verified").putBoolean("enabled", false).apply()
            _state.value = _state.value.copy(installed = false, enabled = false, message = null)
            val deleted = withContext(Dispatchers.IO) {
                val removed = !model.exists() || model.delete()
                val part = File(directory, "import.part")
                val partialRemoved = !part.exists() || part.delete()
                val cache = File(context.cacheDir, "local-ai-runtime")
                val cacheRemoved = !cache.exists() || cache.deleteRecursively()
                removed && partialRemoved && cacheRemoved
            }
            _state.value = _state.value.copy(installed = false, enabled = false,
                message = if (deleted) "Modell entfernt." else "Geräte-KI aus. Datei konnte nicht entfernt werden.")
            deleted
        }
    }

    suspend fun explain(answer: Answer, snapshot: Snapshot, question: Question? = null): String? {
        val prompt = answer.deviceCoachPrompt(snapshot, question) ?: return null
        return generate(prompt, ::acceptedDeviceCoachExplanation)
    }

    internal suspend fun generateImpulse(persona: String): String? {
        val style = when (persona.uppercase(java.util.Locale.ROOT)) {
            "BEAST" -> "energiegeladen und respektvoll"
            "MENTOR" -> "warm und ermutigend"
            "STRATEGIST" -> "klar und strategisch"
            else -> "motivierend und knapp"
        }
        return generate("Schreibe einen einzigen kurzen deutschen Motivationssatz für Krafttraining. Stil: $style. " +
            "Keine persönliche Behauptung, keine Zahlen, keine Diagnosen, keine Links, kein toxischer Leistungsdruck.", ::validatedGeneratedImpulse)
    }

    private suspend fun generate(prompt: String, accept: (String?) -> String?): String? {
        if (!_state.value.enabled || !runtime || !supported() || !modelInstalled || !lock.tryLock()) return null
        try {
            if (!enoughResources()) {
                _state.value = _state.value.copy(message = "Gerade nicht genug freie Ressourcen oder das Gerät ist zu warm. Der Offline-Coach bleibt verfügbar.")
                return null
            }
            _state.value = _state.value.copy(generating = true, message = null)
            val result = accept(withTimeoutOrNull(45_000L) { request(prompt) })
            if (result == null) _state.value = _state.value.copy(message = "Keine passende Modellantwort. Der Offline-Coach bleibt verfügbar.")
            return result
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            _state.value = _state.value.copy(message = "Geräte-KI gerade nicht verfügbar. Der Offline-Coach bleibt verfügbar.")
            return null
        } finally {
            _state.value = _state.value.copy(generating = false)
            lock.unlock()
        }
    }

    /** Binder data stays on this device. Native process death or timeouts return a local fallback. */
    private suspend fun request(prompt: String): String? = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            var remote: Messenger? = null
            var bound = false
            var finished = false
            lateinit var connection: ServiceConnection
            fun cleanup(cancel: Boolean) {
                if (finished) return
                finished = true
                if (cancel) runCatching { remote?.send(Message.obtain(null, CANCEL)) }
                remote = null
                if (bound) {
                    bound = false
                    runCatching { context.unbindService(connection) }
                }
            }
            fun complete(answer: String?) {
                if (finished) return
                cleanup(false)
                if (continuation.isActive) continuation.resume(answer)
            }
            val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
                if (message.what != RESULT) false else {
                    val text = if (message.data.getBoolean("ok")) message.data.getString("answer") else null
                    complete(text)
                    true
                }
            })
            connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    if (finished || !continuation.isActive) { cleanup(true); return }
                    val messenger = Messenger(binder)
                    remote = messenger
                    val query = Message.obtain(null, GENERATE).apply {
                        data = Bundle().apply { putString("prompt", prompt) }
                        replyTo = reply
                    }
                    try { messenger.send(query) } catch (_: Exception) { complete(null) }
                }
                override fun onServiceDisconnected(name: ComponentName) = complete(null)
                override fun onBindingDied(name: ComponentName) = complete(null)
                override fun onNullBinding(name: ComponentName) = complete(null)
            }
            continuation.invokeOnCancellation { handler.post { cleanup(true) } }
            try {
                if (!continuation.isActive) cleanup(true)
                else {
                    val intent = Intent().setClassName(context.packageName, DEVICE_AI_SERVICE)
                    bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                    if (!bound) complete(null)
                }
            } catch (_: Exception) { complete(null) }
        }
    }

    private class DeviceCoachStorageException : Exception()

    companion object {
        @Volatile private var instance: DeviceCoach? = null
        fun get(context: Context): DeviceCoach = instance ?: synchronized(this) {
            instance ?: DeviceCoach(context.applicationContext).also { instance = it }
        }
    }
}
