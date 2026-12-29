package de.gymos

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.IOException
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

private const val BETA_CONSENT = "coach-cloud-v1"
private const val BETA_TIMEOUT_MS = 5_000L
private const val BETA_MAX_RESPONSE = 16_384L
private const val BETA_MAX_DELTA = 180_000
private const val BETA_MAX_SESSIONS = 366
private const val BETA_MAX_SETS = 20_000
private val betaPeriods = setOf("Heute", "Gestern", "Woche", "Vorwoche", "Monat", "Vormonat", "Zuletzt")
private val betaStyles = setOf("Beast", "Strategist", "Mentor", "Mix")
private const val SUMMARY_QUESTION = "Fasse meine Trainingseinheiten zusammen."
private const val COMPARISON_QUESTION = "Erkläre die Veränderung meiner Wiederholungsleistung."
private val betaQuestions =
    setOf(SUMMARY_QUESTION, COMPARISON_QUESTION).flatMap { q ->
        listOf(q) + betaPeriods.map { period -> "$q Zeitraum: $period." }
    }.toSet()

/** No original free-form question, ID, exercise label, load, or note enters the beta request. */
@Serializable
internal data class CloudCoachBetaFacts(
    val sessions: Int,
    val workingSets: Int,
    val repetitionsDelta: Int?,
    val truncated: Boolean,
)

@Serializable
internal data class CloudCoachBetaRequest(
    val question: String,
    val style: String,
    val facts: CloudCoachBetaFacts,
    val mode: String = "beta",
    val action: String = "ask",
    val consent: String = BETA_CONSENT,
) {
    fun valid(): Boolean =
        mode == "beta" && action == "ask" && consent == BETA_CONSENT &&
            question in betaQuestions && style in betaStyles &&
            facts.sessions in 1..BETA_MAX_SESSIONS &&
            facts.workingSets in 1..BETA_MAX_SETS &&
            (facts.repetitionsDelta == null ||
                facts.repetitionsDelta in -BETA_MAX_DELTA..BETA_MAX_DELTA) &&
            (question.startsWith(SUMMARY_QUESTION) || facts.repetitionsDelta != null)
}

internal fun Answer.cloudCoachBetaRequest(style: String): CloudCoachBetaRequest? {
    if (painStop || options.isNotEmpty() || evidence.isEmpty()) return null
    val question = when {
        context.intent == "Bilanz" && kind == "Belegt" -> SUMMARY_QUESTION
        context.intent == "Vergleich" && repetitionsDelta != null -> COMPARISON_QUESTION
        else -> return null
    }
    val delta = if (question == COMPARISON_QUESTION) repetitionsDelta else null
    if (delta != null && delta !in -BETA_MAX_DELTA..BETA_MAX_DELTA) return null

    // Count only locally verified working sets, distinct by row ID. IDs never leave the device.
    val seen = HashSet<String>()
    val sessions = HashSet<String>()
    var rows = 0
    var truncated = false
    for (effort in evidence) {
        for (row in effort.work) {
            if (!row.working || (delta != null && row.kind != WORK)) continue
            if (row.id in seen) continue
            if (rows == BETA_MAX_SETS) {
                truncated = true
                continue
            }
            if (effort.session.id !in sessions && sessions.size == BETA_MAX_SESSIONS) {
                truncated = true
                continue
            }
            seen.add(row.id)
            sessions.add(effort.session.id)
            rows++
        }
    }
    if (rows == 0 || sessions.isEmpty()) return null
    val period = context.period.takeIf { it in betaPeriods }
    return CloudCoachBetaRequest(
        question = question + (period?.let { " Zeitraum: $it." } ?: ""),
        style = style.takeIf { it in betaStyles } ?: "Strategist",
        facts = CloudCoachBetaFacts(sessions.size, rows, delta, truncated),
    )
}

/** Canonical base64url (32 random bytes, no padding). Never print, copy or expose credentials. */
internal object CloudCoachBetaCredential {
    private const val DEVICE_PREFIX = "gym_beta_"
    private const val INVITE_PREFIX = "gym_invite_"

    private fun valid(value: String, prefix: String): Boolean {
        if (!value.startsWith(prefix)) return false
        val encoded = value.substring(prefix.length)
        if (!encoded.matches(Regex("[A-Za-z0-9_-]{43}"))) return false
        val bytes = try {
            Base64.getUrlDecoder().decode(encoded)
        } catch (_: IllegalArgumentException) {
            return false
        }
        return try {
            bytes.size == 32 &&
                Base64.getUrlEncoder().withoutPadding().encodeToString(bytes) == encoded
        } finally {
            bytes.fill(0)
        }
    }

    fun validDevice(token: String) = valid(token, DEVICE_PREFIX)
    fun validInvite(token: String) = valid(token, INVITE_PREFIX)

    fun create(): String {
        val bytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        return try {
            DEVICE_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)
        } finally {
            bytes.fill(0)
        }
    }
}

internal enum class CloudCoachBetaStatus {
    OFF, VERIFICATION_REQUIRED, ENABLED, REVOCATION_PENDING,
}

internal class CloudCoachBetaRecord(val token: String, val status: CloudCoachBetaStatus) {
    init {
        require(CloudCoachBetaCredential.validDevice(token) && status != CloudCoachBetaStatus.OFF)
    }

    override fun toString() = "CloudCoachBetaRecord(status=$status)"
}

internal interface CloudCoachBetaStorage {
    suspend fun read(): CloudCoachBetaRecord?
    suspend fun save(record: CloudCoachBetaRecord)
    suspend fun clear()
}

/** Credential and consent state are encrypted together, with no backup or plaintext preference. */
internal class EncryptedCloudCoachBetaStorage(context: Context, storageId: String = "default", private val consentVersion: String = BETA_CONSENT) :
    CloudCoachBetaStorage {
    init {
        require(Regex("[A-Za-z0-9_-]{1,60}").matches(storageId))
        require(consentVersion in setOf(BETA_CONSENT, CONVERSATION_V2))
        require((consentVersion == CONVERSATION_V2) == storageId.startsWith("conversation-v2"))
    }

    private val lock = Mutex()
    private val file = AtomicFile(File(context.noBackupFilesDir, "coach-cloud-beta-$storageId.v1"))
    private val alias = "gymos.coach.cloud.beta.aes.$storageId.v1"

    private fun keystore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun key(create: Boolean): SecretKey? {
        val store = keystore()
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        if (!create) return null
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
                ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }
    }

    override suspend fun read(): CloudCoachBetaRecord? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (!file.baseFile.exists() || file.baseFile.length() !in 29..256) return@withLock null
            try {
                val encoded = file.readFully()
                if (encoded.size !in 29..256) return@withLock null
                val secret = key(false) ?: return@withLock null
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, secret, GCMParameterSpec(128, encoded, 0, 12))
                val plaintext = cipher.doFinal(encoded, 12, encoded.size - 12)
                try {
                    val parts = plaintext.toString(Charsets.US_ASCII).split('|')
                    if (parts.size != 3 || parts[0] != consentVersion) return@withLock null
                    CloudCoachBetaRecord(parts[2], CloudCoachBetaStatus.valueOf(parts[1]))
                } finally {
                    plaintext.fill(0)
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    override suspend fun save(record: CloudCoachBetaRecord) = withContext(Dispatchers.IO) {
        lock.withLock {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, requireNotNull(key(true)))
            check(cipher.iv.size == 12)
            val plaintext =
                "$consentVersion|${record.status.name}|${record.token}".toByteArray(Charsets.US_ASCII)
            val ciphertext = try {
                cipher.doFinal(plaintext)
            } finally {
                plaintext.fill(0)
            }
            val stream = file.startWrite()
            try {
                stream.write(cipher.iv)
                stream.write(ciphertext)
                file.finishWrite(stream)
            } catch (e: Exception) {
                file.failWrite(stream)
                throw e
            }
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        lock.withLock {
            // Invalidate ciphertext even if deletion of its file fails.
            runCatching { keystore().deleteEntry(alias) }
            file.delete()
            check(!file.baseFile.exists())
        }
    }
}

internal interface CloudCoachBetaGateway {
    val configured: Boolean
    suspend fun enroll(token: String, invite: String): Boolean
    suspend fun verify(token: String): Boolean
    suspend fun ask(token: String, payload: CloudCoachBetaRequest): String?
    suspend fun askConversation(token: String, payload: ClaimedConversation): String? = null
    suspend fun revoke(token: String): Boolean
}

/** The install token goes only to the configured HTTPS proxy, never to the model provider. */
internal class CloudCoachBetaHttps(
    url: String,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .callTimeout(BETA_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .build(),
    private val consentVersion: String = BETA_CONSENT,
    private val conversationEnabled: Boolean = CONVERSATION_V2_AUTHORIZED,
) : CloudCoachBetaGateway {
    private val endpoint = url.toHttpUrlOrNull()?.takeIf {
        consentVersion in setOf(BETA_CONSENT, CONVERSATION_V2) && it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
            it.query == null && it.fragment == null && it.encodedPath == "/api/coach"
    }
    override val configured get() = endpoint != null

    private fun control(action: String, invite: String? = null) =
        buildJsonObject {
            put("mode", "beta")
            put("action", action)
            put("consent", consentVersion)
            if (invite != null) put("invite", invite)
        }.toString()

    private fun JsonObject?.confirmed(key: String): Boolean {
        if (this == null || keys != setOf(key)) return false
        val value = get(key) as? JsonPrimitive ?: return false
        return !value.isString && value.booleanOrNull == true
    }

    override suspend fun enroll(token: String, invite: String): Boolean =
        (consentVersion != CONVERSATION_V2 || conversationEnabled) && CloudCoachBetaCredential.validInvite(invite) &&
            post(token, control("enroll", invite)).confirmed("authorized")

    override suspend fun verify(token: String): Boolean =
        (consentVersion != CONVERSATION_V2 || conversationEnabled) && post(token, control("verify")).confirmed("authorized")

    override suspend fun revoke(token: String): Boolean =
        post(token, control("revoke")).confirmed("revoked")

    override suspend fun ask(token: String, payload: CloudCoachBetaRequest): String? {
        if (consentVersion != BETA_CONSENT || !payload.valid()) return null
        val json = post(token, backupFormat.encodeToString(CloudCoachBetaRequest.serializer(), payload))
        if (json == null || json.keys != setOf("answer")) return null
        val value = json["answer"] as? JsonPrimitive ?: return null
        if (!value.isString) return null
        return value.content.trim().takeIf { answer ->
            answer.isNotBlank() && answer.length <= 1_500 &&
                answer.none { it.isISOControl() && it !in listOf('\n', '\t') }
        }
    }

    override suspend fun askConversation(token: String, payload: ClaimedConversation): String? {
        if (consentVersion != CONVERSATION_V2 || !conversationEnabled) return null
        val wire = payload.wireForTransport() ?: return null
        val json = post(token, wire) ?: return null
        if (json.keys != setOf("answer")) return null
        val value = json["answer"] as? JsonPrimitive ?: return null
        if (!value.isString) return null
        return acceptedConversationAnswer(value.content, payload.preview.facts)
    }

    private suspend fun post(token: String, payload: String): JsonObject? {
        val target = endpoint ?: return null
        if (!CloudCoachBetaCredential.validDevice(token) || payload.length > 4_096) return null
        return suspendCancellableCoroutine { continuation ->
            val request = Request.Builder()
                .url(target)
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .header("Cache-Control", "no-store")
                .post(payload.toRequestBody("application/json".toMediaType()))
                .build()
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resume(null)
                }

                override fun onResponse(call: Call, response: Response) {
                    val parsed = response.use {
                        if (it.code != 200) null
                        else try {
                            val source = it.body?.source()
                            if (source == null || source.request(BETA_MAX_RESPONSE + 1)) null
                            else backupFormat.parseToJsonElement(source.readUtf8()) as? JsonObject
                        } catch (_: IOException) {
                            null
                        } catch (_: IllegalArgumentException) {
                            null
                        }
                    }
                    continuation.resume(parsed)
                }
            })
        }
    }
}

/**
 * One instance per ViewModel. Consent is explicit, never granted by reload, and revocation
 * immediately stops new explanations and cancels outstanding requests. A pending enrollment
 * retains the same key for the explicit zero-model-call verification after ambiguous transport.
 */
internal class CloudCoachBeta(
    private val storage: CloudCoachBetaStorage,
    private val gateway: CloudCoachBetaGateway,
) {
    constructor(context: Context, storageId: String = "default") :
        this(EncryptedCloudCoachBetaStorage(context, storageId), CloudCoachBetaHttps(BuildConfig.COACH_URL))

    val configured get() = gateway.configured
    private val control = Mutex()
    private val requestLock = Mutex()
    private val gate = Any()
    private val blocked = AtomicBoolean(true)
    private val revoking = AtomicBoolean(false)
    private val revokeEpoch = AtomicLong(0)
    private val activeJobs = mutableSetOf<Job>()
    // Only kept in RAM if storage fails during revocation, never used for inference.
    private var volatileRevocation: CloudCoachBetaRecord? = null
    private val mutableStatus = MutableStateFlow(CloudCoachBetaStatus.OFF)
    val status = mutableStatus.asStateFlow()
    private val mutableBusy = MutableStateFlow(false)
    val busy = mutableBusy.asStateFlow()

    private suspend fun read(): CloudCoachBetaRecord? = try {
        storage.read()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    suspend fun reload() = control.withLock {
        val epoch = revokeEpoch.get()
        val record = read()
        synchronized(gate) {
            if (epoch != revokeEpoch.get() || revoking.get()) return@synchronized
            val next = record?.status ?: CloudCoachBetaStatus.OFF
            blocked.set(!configured || next != CloudCoachBetaStatus.ENABLED)
            revoking.set(next == CloudCoachBetaStatus.REVOCATION_PENDING)
            mutableStatus.value = next
        }
    }

    private fun activate(epoch: Long): Boolean = synchronized(gate) {
        if (epoch != revokeEpoch.get() || revoking.get()) return@synchronized false
        blocked.set(false)
        mutableStatus.value = CloudCoachBetaStatus.ENABLED
        true
    }

    /** Must be called only after the user explicitly confirms this consent disclosure. */
    suspend fun enroll(invite: String, consentAccepted: Boolean): Boolean {
        if (!configured || !consentAccepted || !CloudCoachBetaCredential.validInvite(invite)) return false
        return control.withLock {
            mutableBusy.value = true
            val epoch = revokeEpoch.get()
            try {
                val existing = read()
                if (existing?.status == CloudCoachBetaStatus.ENABLED ||
                    existing?.status == CloudCoachBetaStatus.REVOCATION_PENDING ||
                    revoking.get() || mutableStatus.value == CloudCoachBetaStatus.REVOCATION_PENDING
                ) return@withLock false
                val token = existing?.token ?: CloudCoachBetaCredential.create()
                blocked.set(true)
                // Never send an enrollment until the token is safely stored for recovery.
                storage.save(CloudCoachBetaRecord(token, CloudCoachBetaStatus.VERIFICATION_REQUIRED))
                synchronized(gate) {
                    if (epoch == revokeEpoch.get() && !revoking.get())
                        mutableStatus.value = CloudCoachBetaStatus.VERIFICATION_REQUIRED
                }
                if (epoch != revokeEpoch.get() || revoking.get()) return@withLock false
                val authorized = withTimeoutOrNull(BETA_TIMEOUT_MS) { gateway.enroll(token, invite) } == true
                if (!authorized || epoch != revokeEpoch.get()) return@withLock false
                storage.save(CloudCoachBetaRecord(token, CloudCoachBetaStatus.ENABLED))
                activate(epoch)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            } finally {
                mutableBusy.value = false
            }
        }
    }

    suspend fun verify(): Boolean {
        if (!configured) return false
        return control.withLock {
            if (revoking.get() ||
                mutableStatus.value != CloudCoachBetaStatus.VERIFICATION_REQUIRED) return@withLock false
            mutableBusy.value = true
            val epoch = revokeEpoch.get()
            try {
                val record = read() ?: return@withLock false
                if (record.status != CloudCoachBetaStatus.VERIFICATION_REQUIRED) return@withLock false
                if (withTimeoutOrNull(BETA_TIMEOUT_MS) { gateway.verify(record.token) } != true ||
                    epoch != revokeEpoch.get()) return@withLock false
                storage.save(CloudCoachBetaRecord(record.token, CloudCoachBetaStatus.ENABLED))
                activate(epoch)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                false
            } finally {
                mutableBusy.value = false
            }
        }
    }

    /** Persists local withdrawal even when the network is unavailable or the UI closes. */
    suspend fun revoke(): Boolean {
        val epoch = synchronized(gate) {
            blocked.set(true)
            revoking.set(true)
            mutableStatus.value = CloudCoachBetaStatus.REVOCATION_PENDING
            revokeEpoch.incrementAndGet()
        }
        synchronized(activeJobs) { activeJobs.toList().forEach { it.cancel() } }
        // Persist withdrawal, and serialize the bounded remote revoke with enrollment.
        // Navigation/cancellation must not accidentally leave an opted-in key on disk.
        return withContext(NonCancellable) {
            control.withLock {
                mutableBusy.value = true
                try {
                    val previous = read() ?: volatileRevocation
                    if (previous != null) {
                        val pending =
                            CloudCoachBetaRecord(previous.token, CloudCoachBetaStatus.REVOCATION_PENDING)
                        try {
                            storage.save(pending)
                        } catch (_: Exception) {
                            // If persistence fails, erase the key rather than remain opted in.
                            // Keep a retry credential in RAM for this session only.
                            volatileRevocation = pending
                            storage.clear()
                        }
                        if (!configured ||
                            withTimeoutOrNull(BETA_TIMEOUT_MS) { gateway.revoke(previous.token) } != true
                        ) return@withLock false
                    }
                    storage.clear()
                    volatileRevocation = null
                    synchronized(gate) {
                        if (epoch == revokeEpoch.get()) {
                            mutableStatus.value = CloudCoachBetaStatus.OFF
                            revoking.set(false)
                        }
                    }
                    true
                } catch (_: Exception) {
                    false
                } finally {
                    mutableBusy.value = false
                }
            }
        }
    }

    suspend fun explain(
        answer: Answer,
        style: String,
        stillSelected: () -> Boolean = { true },
    ): String? {
        val payload = answer.cloudCoachBetaRequest(style) ?: return null
        return guardedAsk(stillSelected) { gateway.ask(it, payload) }
    }

    suspend fun converse(confirmed: ConfirmedConversation, stillSelected: () -> Boolean): String? {
        val payload = ClaimedConversation.consume(confirmed) ?: return null
        return guardedAsk(stillSelected) { acceptedConversationAnswer(gateway.askConversation(it, payload), payload.preview.facts) }
    }

    private suspend fun guardedAsk(stillSelected: () -> Boolean, request: suspend (String) -> String?): String? {
        if (!configured || blocked.get() || status.value != CloudCoachBetaStatus.ENABLED ||
            !stillSelected()) return null
        return requestLock.withLock {
            if (blocked.get() || status.value != CloudCoachBetaStatus.ENABLED || !stillSelected())
                return@withLock null
            coroutineScope {
                val task = async(start = CoroutineStart.LAZY) {
                    val record = read()
                    if (record?.status != CloudCoachBetaStatus.ENABLED || blocked.get() ||
                        !stillSelected()) null
                    else withTimeoutOrNull(BETA_TIMEOUT_MS) {
                        try {
                            if (!stillSelected()) null else request(record.token)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            null
                        }
                    }?.takeIf { !blocked.get() && status.value == CloudCoachBetaStatus.ENABLED && stillSelected() }
                }
                synchronized(activeJobs) {
                    if (blocked.get() || !stillSelected()) task.cancel() else activeJobs.add(task)
                }
                try {
                    task.await()?.trim()?.takeIf {
                        !blocked.get() && status.value == CloudCoachBetaStatus.ENABLED &&
                            stillSelected() && it.isNotBlank() && it.length <= 1_500
                    }
                } catch (e: CancellationException) {
                    currentCoroutineContext().ensureActive()
                    null
                } finally {
                    synchronized(activeJobs) { activeJobs.remove(task) }
                }
            }
        }
    }

    /** Standalone integration, with deterministic local answer and optional supplemental explanation. */
    fun engine(): CoachAnswerEngine = object : CoachAnswerEngine {
        override fun ask(a: Analysis, q: Question): Answer = LocalCoach.ask(a, q)

        override suspend fun answer(a: Analysis, q: Question): Answer {
            val local = ask(a, q)
            return explain(local, a.data.options.persona)?.let { local.copy(onlineExplanation = it) } ?: local
        }
    }
}
