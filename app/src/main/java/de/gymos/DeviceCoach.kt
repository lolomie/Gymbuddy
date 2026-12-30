package de.gymos

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationExitInfo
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
import android.os.SystemClock
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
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
private const val RECOVERY_REVISION = 3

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
    private val modelInstalled get() = try { model.isFile && model.length() == DeviceCoachArtifact.BYTES &&
        prefs.getString("verified", null) == DeviceCoachArtifact.SHA256 } catch (_: Exception) { false }
    private val startup = try {
        deviceCoachStartup(prefs.getBoolean("enabled", false), prefs.getBoolean("generationPending", false),
            prefs.getInt("recoveryRevision", 0) != RECOVERY_REVISION).also { result ->
            if (result.failure != null || prefs.getInt("recoveryRevision", 0) != RECOVERY_REVISION) {
                val editor = prefs.edit().putInt("recoveryRevision", RECOVERY_REVISION)
                if (result.failure != null) editor.putBoolean("enabled", false).putBoolean("generationPending", false)
                    .putString("lastFailure", result.failure.name)
                if (!editor.commit()) throw IllegalStateException("recovery state unavailable")
            }
        }
    } catch (_: Exception) { DeviceCoachStartup(false, DeviceCoachFailure.STORAGE) }
    @Volatile private var cooldownUntil = 0L
    private val _state = MutableStateFlow(DeviceCoachState(runtime, supported(), modelInstalled,
        runtime && supported() && modelInstalled && startup.enabled, message = startup.failure?.message))
    val state = _state.asStateFlow()

    private fun resourceSnapshot(): ResourceSnapshot {
        val manager = activity
        val memory = runCatching { ActivityManager.MemoryInfo().also { manager?.getMemoryInfo(it) ?: error("manager unavailable") } }.getOrNull()
        val lowRam = runCatching { manager?.isLowRamDevice }.getOrNull()
        val thermalApi = Build.VERSION.SDK_INT >= 29
        val thermal = if (thermalApi) runCatching {
            context.getSystemService(PowerManager::class.java)?.currentThermalStatus
        }.getOrNull() else null
        return ResourceSnapshot(runtime, Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a"),
            lowRam, memory?.totalMem, memory?.availMem, memory?.threshold, memory?.lowMemory, thermal, thermalApi)
    }
    private fun supported(): Boolean {
        val s = resourceSnapshot()
        return DeviceCoachTiers.support(DeviceCoachTier.STANDARD, s.runtime, s.arm64, s.lowRamDevice != false, s.totalBytes ?: 0L)
    }

    fun setEnabled(enabled: Boolean) {
        val old = _state.value
        if (enabled && (old.busy || !old.runtimeAvailable || !old.supportedDevice || !old.installed)) return
        val saved = try { prefs.edit().putBoolean("enabled", enabled).commit() } catch (_: Exception) { false }
        _state.value = old.copy(enabled = enabled && saved, message = if (saved) null else DeviceCoachFailure.STORAGE.message)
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
        return generate(prompt, ::acceptedDeviceCoachExplanation, ::deviceCoachOutputRejection)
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

    private suspend fun generate(prompt: String, accept: (String?) -> String?, outputFilter: ((String?) -> DeviceOutputRejection?)? = null): String? {
        if (!_state.value.enabled || !runtime || prompt.isBlank() || prompt.length > DeviceCoachArtifact.MAX_PROMPT_CHARS || !lock.tryLock()) return null
        var pendingWritten = false
        var failure: DeviceCoachFailure? = null
        var phase = DeviceAttemptPhase.APP_PREFLIGHT
        var attempted = false
        var workerDiagnostic: DeviceWorkerDiagnostic? = null
        var outputRejection: DeviceOutputRejection? = null
        try {
            if (SystemClock.elapsedRealtime() < cooldownUntil) {
                _state.value = _state.value.copy(message = "Die vorige Geräte-KI wird noch beendet. Versuche es in einigen Sekunden erneut.")
                return null
            }
            attempted = true
            failure = standardBlock(resourceSnapshot(), modelInstalled, _state.value.enabled)
            if (failure != null) return null
            // Commit before IPC. A crash or full process kill leaves a persistent, content-free marker.
            _state.value = _state.value.copy(generating = true, message = null)
            pendingWritten = true // The write may survive cancellation during the dispatcher handoff.
            val committed = withContext(NonCancellable + Dispatchers.IO) {
                try { prefs.edit().putBoolean("generationPending", true)
                    .remove("lastWorkerDiagnostic")
                    .remove("lastOutputRejection")
                    .putLong("generationStartedMs", System.currentTimeMillis()).commit() }
                catch (_: Exception) { false }
            }
            if (!committed) { failure = DeviceCoachFailure.STORAGE; return null }
            currentCoroutineContext().ensureActive()
            // Recheck the permission and resources after async disk work, immediately before spawn.
            phase = DeviceAttemptPhase.BEFORE_IPC
            failure = standardBlock(resourceSnapshot(), modelInstalled, _state.value.enabled)
            if (failure != null) return null
            phase = DeviceAttemptPhase.WORKER_RESULT
            val response = withTimeoutOrNull(45_000L) { request(prompt) }
                ?: DeviceRequestResult(failure = DeviceCoachFailure.TIMEOUT)
            workerDiagnostic = response.workerDiagnostic
            failure = response.failure
            if (failure != null) return null
            val result = accept(response.answer)
            if (result == null) {
                failure = DeviceCoachFailure.REJECTED
                outputRejection = outputFilter?.invoke(response.answer)
            } else phase = DeviceAttemptPhase.SUCCESS
            return result
        } catch (e: CancellationException) {
            // Normal cancellation is not a crash, but allow native teardown time before another request.
            if (pendingWritten) failure = DeviceCoachFailure.CANCELLED
            throw e
        } catch (_: Exception) {
            failure = DeviceCoachFailure.WORKER_ERROR
            return null
        } finally {
            try {
                if (failure == DeviceCoachFailure.CANCELLED || failure == DeviceCoachFailure.TIMEOUT)
                    cooldownUntil = SystemClock.elapsedRealtime() + 6_000L
                var disable = failure?.requiresRetry == true
                if (disable) _state.value = _state.value.copy(enabled = false, message = failure?.message)
                if (pendingWritten || disable) {
                    val saved = withContext(NonCancellable + Dispatchers.IO) {
                        try {
                            val editor = prefs.edit().putBoolean("generationPending", false)
                            if (disable) editor.putBoolean("enabled", false)
                            if (failure == null) editor.remove("lastFailure") else editor.putString("lastFailure", failure?.name)
                            editor.commit()
                        } catch (_: Exception) { false }
                    }
                    if (!saved) { disable = true; failure = DeviceCoachFailure.STORAGE }
                }
                if (attempted) {
                    // Separate bounded latest-attempt status from the old process recovery journal.
                    withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { prefs.edit().putString("lastAttemptOutcome", failure?.name ?: "ANSWER")
                            .putString("lastAttemptPhase", phase.name)
                            .putString("lastWorkerDiagnostic", workerDiagnostic?.encode())
                            .putString("lastOutputRejection", if (failure == DeviceCoachFailure.REJECTED) outputRejection?.name else null)
                            .putLong("lastAttemptAtMs", System.currentTimeMillis()).commit() }
                    }
                }
                if (disable) _state.value = _state.value.copy(enabled = false, message = failure?.message)
                else if (failure != null) _state.value = _state.value.copy(message = failure?.message)
            } finally {
                _state.value = _state.value.copy(generating = false)
                lock.unlock()
            }
        }
    }

    /** Binder data stays on this device. Native process death or timeouts return a local fallback. */
    private suspend fun request(prompt: String): DeviceRequestResult = withContext(Dispatchers.Main.immediate) {
        suspendCancellableCoroutine { continuation ->
            val handler = Handler(Looper.getMainLooper())
            val requestId = java.util.UUID.randomUUID().toString()
            var remote: Messenger? = null
            var bound = false
            var finished = false
            lateinit var connection: ServiceConnection
            fun cleanup(cancel: Boolean) {
                if (finished) return
                finished = true
                if (cancel) runCatching { remote?.send(Message.obtain(null, CANCEL).apply { data = Bundle().apply { putString("requestId",requestId) } }) }
                remote = null
                if (bound) {
                    bound = false
                    runCatching { context.unbindService(connection) }
                }
            }
            fun complete(result: DeviceRequestResult) {
                if (finished) return
                cleanup(false)
                if (continuation.isActive) continuation.resume(result)
            }
            val reply = Messenger(Handler(Looper.getMainLooper()) { message ->
                if (message.what != RESULT) false else {
                    val result = try {
                        val data = message.data
                        @Suppress("DEPRECATION")
                        val diagnostic = runCatching { if (data.get("sawText") is Boolean && data.get("sawThought") is Boolean)
                            DeviceWorkerDiagnostic.parse(listOf(
                            data.getString("workerPhase"), data.getString("workerDetail"), data.getString("verifyTime"),
                            data.getString("initTime"), data.getString("firstTextTime"), data.getString("totalTime"),
                            if (data.getBoolean("sawText")) "1" else "0",
                            if (data.getBoolean("sawThought")) "1" else "0",
                        ).joinToString("|")) else null }.getOrNull()
                        acceptedDeviceRequest(data.getBoolean("ok"), data.getString("status"), data.getString("answer"))
                            .copy(workerDiagnostic = diagnostic)
                    } catch (_: Exception) { DeviceRequestResult(failure = DeviceCoachFailure.PROTOCOL) }
                    complete(result)
                    true
                }
            })
            connection = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                    try {
                        if (finished || !continuation.isActive) { cleanup(true); return }
                        val messenger = Messenger(binder)
                        remote = messenger
                        val query = Message.obtain(null, GENERATE).apply {
                            data = Bundle().apply { putString("prompt", prompt); putString("requestId", requestId) }
                            replyTo = reply
                        }
                        messenger.send(query)
                    } catch (_: Exception) { complete(DeviceRequestResult(failure = DeviceCoachFailure.BIND_FAILED)) }
                }
                override fun onServiceDisconnected(name: ComponentName) = complete(DeviceRequestResult(failure = DeviceCoachFailure.WORKER_DIED))
                override fun onBindingDied(name: ComponentName) = complete(DeviceRequestResult(failure = DeviceCoachFailure.WORKER_DIED))
                override fun onNullBinding(name: ComponentName) = complete(DeviceRequestResult(failure = DeviceCoachFailure.BIND_FAILED))
            }
            continuation.invokeOnCancellation { handler.post { cleanup(true) } }
            try {
                if (!continuation.isActive) cleanup(true)
                else {
                    val intent = Intent().setClassName(context.packageName, DEVICE_AI_SERVICE)
                    bound = context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
                    if (!bound) complete(DeviceRequestResult(failure = DeviceCoachFailure.BIND_FAILED))
                }
            } catch (_: Exception) { complete(DeviceRequestResult(failure = DeviceCoachFailure.BIND_FAILED)) }
        }
    }

    /** On demand only, from Android's own exit metadata. Never read traces or upload diagnostics. */
    suspend fun technicalStatus(): String = withContext(Dispatchers.IO) {
        val last = try { prefs.getString("lastFailure", null)?.let { DeviceCoachFailure.valueOf(it) } } catch (_: Exception) { null }
        val snapshot = resourceSnapshot()
        val current = standardBlock(snapshot, modelInstalled, _state.value.enabled)
        val attempt = runCatching {
            val value = prefs.getString("lastAttemptOutcome", null)
            val typed = value?.takeIf { it == "ANSWER" || DeviceCoachFailure.entries.any { f -> f.name == it } }
            val phase = prefs.getString("lastAttemptPhase", null)?.takeIf { v -> DeviceAttemptPhase.entries.any { it.name == v } }
            val whenMs = prefs.getLong("lastAttemptAtMs", 0L)
            if (typed == null || phase == null || whenMs <= 0L) null
            else "$typed · $phase · vor ${((System.currentTimeMillis()-whenMs)/60_000L).coerceAtLeast(0L)} Min."
        }.getOrNull()
        val worker = runCatching { DeviceWorkerDiagnostic.parse(prefs.getString("lastWorkerDiagnostic", null)) }.getOrNull()
        val outputRejection = runCatching {
            if (prefs.getString("lastAttemptOutcome", null) == DeviceCoachFailure.REJECTED.name)
                parseDeviceOutputRejection(prefs.getString("lastOutputRejection", null)) else null
        }.getOrNull()
        val fallback = "${snapshot.technicalText()}\nAktuelle Vorprüfung: ${current?.name ?: "BEREIT"}." +
            "\nLetzter Anfrageversuch: ${attempt ?: "noch nicht erfasst"}." +
            (worker?.let { "\n${it.display()}" } ?: "") +
            (outputRejection?.let { "\nAusgabefilter: ${it.name}." } ?: "") +
            "\nSicherheits-/Prozessverlauf: ${last?.name ?: "kein gespeicherter Status"}. "
        if (Build.VERSION.SDK_INT < 30) return@withContext fallback + "Android stellt keine Prozessdiagnose bereit."
        try {
            val recent = activity?.getHistoricalProcessExitReasons(context.packageName,0,8).orEmpty().filter {
                it.processName == context.packageName || it.processName == context.packageName + ":localai"
            }.firstOrNull {
                System.currentTimeMillis() - it.timestamp in 0..86_400_000L && it.reason in setOf(
                    ApplicationExitInfo.REASON_CRASH, ApplicationExitInfo.REASON_CRASH_NATIVE,
                    ApplicationExitInfo.REASON_ANR, ApplicationExitInfo.REASON_LOW_MEMORY,
                    ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE, ApplicationExitInfo.REASON_SIGNALED)
            }
            if (recent == null) fallback + "Kein passender Prozessabbruch in den letzten 24 Stunden gefunden."
            else {
                val process = if (recent.processName.endsWith(":localai")) "KI-Prozess" else "App-Prozess"
                val minutes = ((System.currentTimeMillis() - recent.timestamp) / 60_000L).coerceAtLeast(0L)
                val phase = recent.processStateSummary?.toString(Charsets.US_ASCII)?.takeIf { it in setOf("verify", "initialize", "conversation", "generate") }?.let { " Phase: $it." }.orEmpty()
                fallback + "$process: Android-Grund ${recent.reason}, Status ${recent.status}, vor $minutes Min., RSS ${recent.rss / 1024L} MB, PSS ${recent.pss / 1024L} MB.$phase"
            }
        } catch (_: Exception) { fallback + "Prozessdiagnose gerade nicht verfügbar." }
    }

    private class DeviceCoachStorageException : Exception()

    companion object {
        @Volatile private var instance: DeviceCoach? = null
        fun get(context: Context): DeviceCoach = instance ?: synchronized(this) {
            instance ?: DeviceCoach(context.applicationContext).also { instance = it }
        }
    }
}
