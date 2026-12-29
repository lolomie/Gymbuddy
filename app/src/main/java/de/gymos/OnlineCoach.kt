package de.gymos

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

private const val COACH_TIMEOUT_MS = 5_000L
private const val MAX_RESPONSE_BYTES = 16_384L

@Serializable
internal data class CoachRequest(val question: String, val facts: CoachFacts, val style: String)

@Serializable
internal data class CoachFacts(
    val efforts: List<CoachEffort>,
    val repetitionsDelta: Int?,
    val painStop: Boolean,
    val truncated: Boolean,
)

@Serializable internal data class CoachEffort(val exercise: String, val sets: List<CoachSet>)

@Serializable internal data class CoachSet(val loadKg: Double?, val reps: Int)

@Serializable private data class CoachReply(val answer: String)

private val publicExercises by lazy { catalog.associateBy { it.id } }
private val externalLoad = setOf("Langhantel", "Kurzhanteln", "Maschine", "Kabelzug")

internal fun Answer.coachRequest(data: Snapshot): CoachRequest? {
    if (painStop || options.isNotEmpty() || evidence.isEmpty()) return null
    val question =
        when {
            context.intent == "Bilanz" && kind == "Belegt" ->
                "Fasse meine Trainingseinheiten zusammen."
            context.intent == "Vergleich" && repetitionsDelta != null ->
                "Erkläre die Veränderung meiner Wiederholungsleistung."
            else -> return null
        }
    val period =
        context.period.takeIf {
            it in setOf("Heute", "Gestern", "Woche", "Vorwoche", "Monat", "Vormonat", "Zuletzt")
        }
    val efforts =
        evidence.takeLast(12).map { effort ->
            val exercise = data.exercise(effort.exercise)
            val public = publicExercises[exercise.id]
            val sets =
                if (repetitionsDelta != null) effort.work.filter { it.kind == WORK }
                else effort.work
            CoachEffort(
                public?.name ?: "Eigene Übung",
                sets.take(30).map {
                    CoachSet(it.kg.takeIf { exercise.gear in externalLoad }, it.reps)
                },
            )
        }
    return CoachRequest(
        question + (period?.let { " Zeitraum: $it." } ?: ""),
        CoachFacts(
            efforts,
            repetitionsDelta,
            painStop,
            evidence.size > 12 || evidence.any { it.work.size > 30 },
        ),
        data.options.persona,
    )
}

internal class OnlineCoach(
    private val requestExplanation: suspend (CoachRequest) -> String?,
    private val timeoutMillis: Long = COACH_TIMEOUT_MS,
) : CoachAnswerEngine {
    override fun ask(a: Analysis, q: Question): Answer = LocalCoach.ask(a, q)

    override suspend fun answer(a: Analysis, q: Question): Answer {
        val local = ask(a, q)
        val request = local.coachRequest(a.data) ?: return local
        val explanation =
            withTimeoutOrNull(timeoutMillis) {
                try {
                    requestExplanation(request)?.trim()?.takeIf {
                        it.isNotBlank() && it.length <= 1_500
                    }
                } catch (_: IOException) {
                    null
                }
            }
        return if (explanation == null) local else local.copy(onlineExplanation = explanation)
    }
}

internal val onlineCoachConfigured
    get() = BuildConfig.COACH_URL.isNotEmpty()

internal fun configuredOnlineCoach(access: CoachOwnerAccess): CoachAnswerEngine =
    if (onlineCoachConfigured)
        OnlineCoach({ payload ->
            val token = access.token()
            if (token == null) null else CoachHttps(BuildConfig.COACH_URL, token).explain(payload)
        })
    else LocalCoach

internal class CoachHttps(
    private val url: String,
    private val secret: String,
    private val client: OkHttpClient =
        OkHttpClient.Builder()
            .callTimeout(COACH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .build(),
) {
    // An authenticated zero-model-call handshake before enabling the opt-in.
    suspend fun verifyOwner(): Boolean = withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $secret")
                .header("Accept", "application/json")
                .post("""{"verify":true}""".toRequestBody("application/json".toMediaType()))
                .build()
            require(request.url.isHttps)
            client.newCall(request).execute().use { response ->
                val source = response.body?.source()
                response.isSuccessful && source != null &&
                    !source.request(1025) &&
                    backupFormat.parseToJsonElement(source.readUtf8())
                        .jsonObject["authorized"]?.jsonPrimitive?.booleanOrNull == true
            }
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    suspend fun explain(payload: CoachRequest): String? =
        suspendCancellableCoroutine { continuation ->
            val request =
                Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $secret")
                    .header("Accept", "application/json")
                    .post(
                        backupFormat
                            .encodeToString(CoachRequest.serializer(), payload)
                            .toRequestBody("application/json".toMediaType())
                    )
                    .build()
            require(request.url.isHttps)
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(
                object : Callback {
                    override fun onFailure(call: Call, e: IOException) {
                        continuation.resume(null)
                    }

                    override fun onResponse(call: Call, response: Response) {
                        val answer =
                            response.use {
                                if (!it.isSuccessful) null
                                else
                                    try {
                                        val source = it.body?.source()
                                        if (
                                            source == null || source.request(MAX_RESPONSE_BYTES + 1)
                                        )
                                            null
                                        else
                                            backupFormat
                                                .decodeFromString(
                                                    CoachReply.serializer(),
                                                    source.readUtf8(),
                                                )
                                                .answer
                                    } catch (_: IOException) {
                                        null
                                    } catch (_: SerializationException) {
                                        null
                                    }
                            }
                        continuation.resume(answer)
                    }
                }
            )
        }
}
