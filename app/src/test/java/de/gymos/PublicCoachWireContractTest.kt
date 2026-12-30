package de.gymos

import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.*
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only a disposable CI workerd loopback fixture. Nothing in androidTest or the app binds it. */
class PublicCoachWireContractTest {
    @Test fun exactFixedRirProtocolUsesOnlyOneSyntheticProviderCall() = runBlocking {
        val origin = System.getenv("GYM_COACH_FIXTURE_URL")
        val bearer = System.getenv("GYM_COACH_FIXTURE_BEARER")
        // Standard unit runs never connect; the dedicated runner demands all six actual wire requests.
        assumeTrue(origin != null && bearer != null)
        val uri = URI(origin!!)
        require(uri.scheme == "http" && uri.host == "127.0.0.1" && uri.port in 1..65535 &&
            uri.userInfo == null && uri.rawQuery == null && uri.rawFragment == null && uri.rawPath.isNullOrEmpty())
        require(bearer!!.matches(Regex("^gym_public_[A-Za-z0-9_-]{43}$")))
        val http = OkHttpClient.Builder().proxy(Proxy.NO_PROXY)
            .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
            .callTimeout(5, TimeUnit.SECONDS).build()
        var requests = 0
        var providers = 0
        var lastJson = ""
        fun exchange(json: String, auth: String? = bearer): PublicCoachWireResponse {
            requests++
            val req = Request.Builder().url("$origin/v1/public-coach")
                .post(json.toRequestBody("application/json".toMediaType()))
            if (auth != null) req.header("Authorization", "Bearer $auth")
            http.newCall(req.build()).execute().use { r ->
                assertEquals("SIMULATION-NOT-ONLINE-AI", r.header("X-Gym-Fixture"))
                assertEquals(requests.toString(), r.header("X-Gym-Wire-Calls"))
                providers = r.header("X-Gym-Synthetic-Provider-Calls")!!.toInt()
                val source = r.body!!.source()
                require(!source.request(4097L)) // bounded body, never log it
                val raw = source.readUtf8()
                return PublicCoachWireResponse(r.code, raw)
            }
        }
        try {
            val topic = recognizeOnlineKnowledgeTopic("Was bedeutet RIR?")
            assertEquals(OnlineKnowledgeTopic.RIR, topic)
            val rir = topic!!
            val requestId = "623c9f96-1a1e-4acb-a516-6cccebae1234"
            val fresh = "623c9f96-1a1e-4acb-a516-6cccebae1235"
            val client = PublicCoachProtocolClient(
                PublicCoachWireTransport { body -> lastJson = body; exchange(body) }, { requestId }
            )
            assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.DISABLED), askOnlineKnowledge(client, rir, false))
            assertNull(recognizeOnlineKnowledgeTopic("Wie lief mein Training?"))
            assertNull(PublicCoachProtocol.encode(OnlineKnowledgeTopic.HYPERTROPHY, requestId))
            assertEquals(0, requests)
            val body = PublicCoachProtocol.encode(rir, requestId)!!
            val expected = buildJsonObject {
                put("action","ask"); put("consent","coach-cloud-public-v1"); put("requestId",requestId)
                put("topic","rir"); put("style","Mentor"); put("facts",JsonNull); put("previewConfirmed",true)
            }
            assertEquals(expected, Json.parseToJsonElement(body))
            assertFalse(body.contains("Was bedeutet"))
            assertEquals(401, exchange(body, null).status)
            assertEquals(401, exchange(body, "gym_public_"+"A".repeat(43)).status)
            val extra = JsonObject(expected + ("personal" to JsonPrimitive("synthetic blocked"))).toString()
            assertEquals(400, exchange(extra).status)
            assertEquals(0, providers)
            val answer = askOnlineKnowledge(client, rir, true)
            assertEquals(OnlineKnowledgeReply.Explanation("RIR ist eine Schätzung, kein objektiver Messwert."), answer)
            assertEquals(body, lastJson)
            assertEquals(4, requests)
            assertEquals(1, providers)
            // Replay of exact ID and a new ID in cooldown must not reach provider or retry.
            assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.UNAVAILABLE), askOnlineKnowledge(client, rir, true))
            val freshClient = PublicCoachProtocolClient(PublicCoachWireTransport { exchange(it) }, { fresh })
            assertEquals(OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.LIMITED), askOnlineKnowledge(freshClient, rir, true))
            assertEquals(6, requests)
            assertEquals(1, providers)
            // Decoder rejects unsupported provenance or added fields without calling the fixture.
            val legitimate = buildJsonObject {
                put("answer", rir.editorial.answer)
                put("sourceIds", buildJsonArray { rir.editorial.sourceIds.forEach { add(it) } })
                put("supplement", "RIR ist eine Schätzung, kein objektiver Messwert.")
                put("source","curated"); put("supplementSource","cloud-model-selected")
            }
            val invalid=OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.INVALID)
            assertEquals(invalid, PublicCoachProtocol.decode(rir,200,JsonObject(legitimate+("usage" to JsonPrimitive(1))).toString()))
            assertEquals(invalid, PublicCoachProtocol.decode(rir,200,JsonObject(legitimate+("sourceIds" to buildJsonArray { add("FIT-WHO-2020") })).toString()))
            assertEquals(invalid, PublicCoachProtocol.decode(rir,200,JsonObject(legitimate+("supplement" to JsonPrimitive("https://example.invalid"))).toString()))
            assertEquals(invalid, PublicCoachProtocol.decode(rir,200,legitimate.toString().dropLast(1)+",\"source\":\"curated\"}"))
            assertEquals(invalid, PublicCoachProtocol.decode(rir,200,"x".repeat(4097)))
            assertEquals(6,requests)
        } finally {
            http.dispatcher.executorService.shutdown()
            http.connectionPool.evictAll()
        }
    }
}
