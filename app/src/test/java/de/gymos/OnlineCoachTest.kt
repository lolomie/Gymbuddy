package de.gymos

import java.io.IOException
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonObject
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class OnlineCoachTest {
    private val fixture = V42Test()
    private val analysis = fixture.analysis()
    private val question =
        Question("Bin ich beim Bankdrücken stärker geworden? Geheime private Notiz.")

    @Test
    fun sendsOnlyAllowedFactsAndKeepsLocalAnswer() = runBlocking {
        var sent: CoachRequest? = null
        val engine =
            OnlineCoach({
                sent = it
                "Die Entwicklung ist in den vergleichbaren Sätzen sichtbar."
            })
        val result = engine.answer(analysis, question)
        val payload = checkNotNull(sent)
        val json = backupFormat.encodeToString(CoachRequest.serializer(), payload)
        assertEquals(
            setOf("question", "facts", "style"),
            backupFormat.parseToJsonElement(json).jsonObject.keys,
        )
        assertFalse(json.contains("Geheime private Notiz"))
        assertFalse(json.contains(fixture.sessions.first().id))
        assertEquals(3, payload.facts.repetitionsDelta)
        assertEquals(
            listOf(62.5),
            payload.facts.efforts.flatMap { it.sets }.map { it.loadKg }.distinct(),
        )
        assertEquals(LocalCoach.ask(analysis, question), result.copy(onlineExplanation = null))
        assertNotNull(result.onlineExplanation)
    }

    @Test
    fun privateAndSafetyQuestionsStayLocal() = runBlocking {
        val engine = OnlineCoach({ error("Unexpected network request") })
        for (text in
            listOf(
                "Kann ich trotz Schmerzen mehr Gewicht nehmen?",
                "Was ist mein Körpergewicht?",
                "Unbekanntes Thema?",
            )) {
            val q = Question(text)
            assertEquals(LocalCoach.ask(analysis, q), engine.answer(analysis, q))
        }
    }

    @Test
    fun customExerciseLabelsAndBodyMassNeverEnterPayload() {
        val custom =
            fixture.ex.copy(
                id = "custom",
                name = "Privater Übungsname",
                note = "Privatnotiz",
                gear = "Körpergewicht",
            )
        val evidence = Effort(fixture.sessions.first(), custom.id, fixture.sets.take(3))
        val answer =
            Answer("Belegt", "Nur lokal", Question("Privattext", "Bilanz"), listOf(evidence))
        val payload =
            checkNotNull(answer.coachRequest(analysis.data.copy(exercises = listOf(custom))))
        val entry = payload.facts.efforts.single()
        assertEquals("Eigene Übung", entry.exercise)
        assertTrue(entry.sets.all { it.loadKg == null })
    }

    @Test
    fun timeoutsOfflineAndRateLimitSilentlyKeepLocalAnswer() = runBlocking {
        val local = LocalCoach.ask(analysis, question)
        var cancelled = false
        val slow =
            OnlineCoach(
                {
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled = true
                    }
                },
                timeoutMillis = 50,
            )
        assertEquals(local, slow.answer(analysis, question))
        assertTrue(cancelled)
        assertEquals(
            local,
            OnlineCoach({ throw IOException("offline") }).answer(analysis, question),
        )

        assertEquals(local, testEngine(429, "").answer(analysis, question))
    }

    @Test
    fun acceptsTheEndpointResponseAndFallsBackOnInvalidJson() = runBlocking {
        val local = LocalCoach.ask(analysis, question)
        val good = testEngine(200, """{"answer":"Deine letzten Sätze sind vergleichbar."}""")
        assertEquals(
            "Deine letzten Sätze sind vergleichbar.",
            good.answer(analysis, question).onlineExplanation,
        )
        assertEquals(
            local,
            testEngine(200, """{"unexpected":"value"}""").answer(analysis, question),
        )
    }

    @Test
    fun ownerCredentialIsRandomAndHasOnlyPublicFingerprint() {
        val first = OwnerCoachCredential.create()
        val second = OwnerCoachCredential.create()
        assertTrue(OwnerCoachCredential.valid(first))
        assertNotEquals(first, second)
        val hash = OwnerCoachCredential.fingerprint(first)
        assertTrue(hash.matches(Regex("[0-9a-f]{64}")))
        assertEquals(hash, OwnerCoachCredential.fingerprint(first))
        assertFalse(OwnerCoachCredential.valid(hash))
    }

    @Test
    fun ownerVerificationRequiresExplicitAuthorizedResponse() = runBlocking {
        fun client(code: Int, json: String) = OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            assertEquals("POST", request.method)
            assertEquals("Bearer local-fixture", request.header("Authorization"))
            val body = Buffer()
            checkNotNull(request.body).writeTo(body)
            assertEquals("""{"verify":true}""", body.readUtf8())
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(code)
                .message("Fixture").body(json.toResponseBody()).build()
        }.build()
        assertTrue(CoachHttps("https://example.invalid", "local-fixture", client(200, """{"authorized":true}""")).verifyOwner())
        assertFalse(CoachHttps("https://example.invalid", "local-fixture", client(401, "{}")).verifyOwner())
        assertFalse(CoachHttps("https://example.invalid", "local-fixture", client(200, """{"authorized":false}""")).verifyOwner())
    }

    private fun testEngine(code: Int, json: String): CoachAnswerEngine {
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    assertTrue(request.url.isHttps)
                    assertEquals("POST", request.method)
                    assertEquals("Bearer local-fixture", request.header("Authorization"))
                    val body = Buffer()
                    checkNotNull(request.body).writeTo(body)
                    assertEquals(
                        setOf("question", "facts", "style"),
                        backupFormat.parseToJsonElement(body.readUtf8()).jsonObject.keys,
                    )
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(code)
                        .message("Fixture")
                        .body(json.toResponseBody())
                        .build()
                }
                .build()
        return OnlineCoach(CoachHttps("https://example.invalid", "local-fixture", client)::explain)
    }
}
