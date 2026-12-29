package de.gymos

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull

internal enum class OnlineKnowledgeTopic(val wire: String) {
    RIR("rir"), RPE("rpe"), HYPERTROPHY("hypertrophy"), VOLUME("volume"),
    PROGRESSION("progression"), FREQUENCY("frequency"), WARMUP("warmup"),
    RESTS("rests"), CARDIO("cardio"), STRENGTH("strength");
    val editorial: FitnessEvidenceTopic get() = FitnessEvidence.topics.single { it.key == wire }
}
internal enum class OnlineKnowledgeFailure { UNAVAILABLE, LIMITED, INVALID, TIMEOUT, DISABLED }
internal sealed interface OnlineKnowledgeReply {
    data class Explanation(val text: String) : OnlineKnowledgeReply
    data class Failure(val reason: OnlineKnowledgeFailure) : OnlineKnowledgeReply
}
/** Only a fixed public topic ID. Never pass Snapshot, Analysis, free text, history or CREW identity. */
internal fun interface OnlineKnowledgeClient {
    suspend fun ask(topic: OnlineKnowledgeTopic): OnlineKnowledgeReply
}
private const val MAX_ONLINE_EXPLANATION = 1800
internal fun safeOnlineKnowledgeText(raw: String): String? {
    if (raw.length > MAX_ONLINE_EXPLANATION) return null
    val value = raw.trim()
    if (value.isBlank() || value.any { it != '\n' && Character.isISOControl(it) }) return null
    if (Regex("(?i)https?://|www\\.|<[^>]*>|\\]\\s*\\(").containsMatchIn(value) ||
        value.any { Character.getType(it) == Character.FORMAT.toInt() }) return null
    return value
}
/** Exactly one adapter call, no automatic retry/fallback provider. */
internal suspend fun askOnlineKnowledge(
    client: OnlineKnowledgeClient, topic: OnlineKnowledgeTopic, consent: Boolean,
    timeoutMillis: Long = 12_000,
): OnlineKnowledgeReply {
    if (!consent) return OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.DISABLED)
    return try {
        withTimeoutOrNull(timeoutMillis) {
            when (val reply = client.ask(topic)) {
                is OnlineKnowledgeReply.Explanation -> safeOnlineKnowledgeText(reply.text)?.let { OnlineKnowledgeReply.Explanation(it) }
                    ?: OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.INVALID)
                is OnlineKnowledgeReply.Failure -> reply
            }
        } ?: OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.TIMEOUT)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        OnlineKnowledgeReply.Failure(OnlineKnowledgeFailure.UNAVAILABLE)
    }
}
