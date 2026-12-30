package de.gymos

import java.util.UUID
import kotlinx.serialization.json.*

/** Dormant, fixed-topic wire codec. No URL, socket, credentials, or app entrypoint. */
internal object PublicCoachProtocol {
    private const val CONSENT = "coach-cloud-public-v1"
    private const val MAX_BYTES = 4096
    private val requestIdPattern = Regex("^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$")
    private val responseFields = setOf("answer", "sourceIds", "supplement", "source", "supplementSource")
    // Only the RIR wire proof is prepared, no other topic can call this gateway yet.
    private val rirSupplements = setOf(
        "RIR ist eine Schätzung, kein objektiver Messwert.",
        "Entscheidend ist, wie viele saubere Wiederholungen noch möglich gewesen wären.",
    )
    fun encode(topic: OnlineKnowledgeTopic, requestId: String): String? {
        if (topic != OnlineKnowledgeTopic.RIR || !requestIdPattern.matches(requestId)) return null
        return buildJsonObject {
            put("action", "ask")
            put("consent", CONSENT)
            put("requestId", requestId)
            put("topic", topic.wire)
            put("style", "Mentor")
            put("facts", JsonNull)
            put("previewConfirmed", true)
        }.toString()
    }

    private fun boundedObject(raw: String): JsonObject? {
        if (raw.length > MAX_BYTES || raw.toByteArray(Charsets.UTF_8).size > MAX_BYTES) return null
        val parsed = runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
        // Expect the exact compact JSON encoding returned by the reviewed backend.
        // Re-encoding also rejects duplicated object keys, trailing tokens, malformed or noncanonical JSON.
        return parsed.takeIf { it.toString() == raw }
    }
    private fun JsonObject.string(key: String) = (get(key) as? JsonPrimitive)?.takeIf { it.isString }?.content
    private fun failure(reason: OnlineKnowledgeFailure) = OnlineKnowledgeReply.Failure(reason)

    fun decode(topic: OnlineKnowledgeTopic, status: Int, raw: String): OnlineKnowledgeReply {
        if (topic != OnlineKnowledgeTopic.RIR) return failure(OnlineKnowledgeFailure.DISABLED)
        val b = boundedObject(raw) ?: return failure(OnlineKnowledgeFailure.INVALID)
        if (status != 200) {
            if (b.keys != setOf("error")) return failure(OnlineKnowledgeFailure.INVALID)
            return when {
                status == 429 && b.string("error") == "rate_limited" -> failure(OnlineKnowledgeFailure.LIMITED)
                status == 503 && b.string("error") == "disabled" -> failure(OnlineKnowledgeFailure.DISABLED)
                status == 502 && b.string("error") == "invalid_answer" -> failure(OnlineKnowledgeFailure.INVALID)
                status == 401 && b.string("error") == "unauthorized" -> failure(OnlineKnowledgeFailure.UNAVAILABLE)
                status == 409 && b.string("error") == "already_claimed" -> failure(OnlineKnowledgeFailure.UNAVAILABLE)
                status == 502 && b.string("error") == "provider_unavailable" -> failure(OnlineKnowledgeFailure.UNAVAILABLE)
                status == 503 && b.string("error") in setOf("unavailable", "budget_unverified") -> failure(OnlineKnowledgeFailure.UNAVAILABLE)
                else -> failure(OnlineKnowledgeFailure.INVALID)
            }
        }
        if (b.keys != responseFields || b.string("source") != "curated" ||
            b.string("supplementSource") != "cloud-model-selected" ||
            b.string("answer") != topic.editorial.answer) return failure(OnlineKnowledgeFailure.INVALID)
        val sources = b["sourceIds"] as? JsonArray ?: return failure(OnlineKnowledgeFailure.INVALID)
        if (sources.size != topic.editorial.sourceIds.size ||
            sources.zip(topic.editorial.sourceIds).any { (actual, expected) ->
                (actual as? JsonPrimitive)?.let { it.isString && it.content == expected } != true
            }) return failure(OnlineKnowledgeFailure.INVALID)
        val supplement = b.string("supplement") ?: return failure(OnlineKnowledgeFailure.INVALID)
        if (supplement !in rirSupplements || safeOnlineKnowledgeText(supplement) != supplement) return failure(OnlineKnowledgeFailure.INVALID)
        return OnlineKnowledgeReply.Explanation(supplement)
    }
}

/** No transport implementation in the app. A caller would need a separately reviewed transport and enrollment. */
internal data class PublicCoachWireResponse(val status: Int, val json: String)
internal fun interface PublicCoachWireTransport {
    suspend fun exchange(json: String): PublicCoachWireResponse
}

internal class PublicCoachProtocolClient(
    private val transport: PublicCoachWireTransport,
    private val requestId: () -> String = { UUID.randomUUID().toString() },
) : OnlineKnowledgeClient {
    override suspend fun ask(topic: OnlineKnowledgeTopic): OnlineKnowledgeReply {
        val body = PublicCoachProtocol.encode(topic, requestId())
            ?: return OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.DISABLED)
        val response = transport.exchange(body)
        return PublicCoachProtocol.decode(topic, response.status, response.json)
    }
}
