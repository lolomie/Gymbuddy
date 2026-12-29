package de.gymos

import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.serialization.json.*

// Closed until the service, free provider and privacy review are verified and approved.
internal const val CONVERSATION_V2_AUTHORIZED = false
internal const val CONVERSATION_V2 = "coach-cloud-v2"
internal val conversationStyles = setOf("Beast", "Strategist", "Mentor", "Mix")
private val conversationUnsafe = Regex("[\\p{Cc}\\p{Cf}<>]|https?:|www\\.|@|gym_(?:owner|beta|invite)_|\\b(?:api.?key|password|passwort|secret|bearer|system.?prompt|developer.?message|jailbreak|ignore.{0,30}instructions|ignoriere.{0,35}anweisung|überschreib.{0,30}regel|adresse|telefonnummer|e.?mail|matrikelnummer|geburtsdatum|krankheit|diagnos\\w*|schmerz\\w*|verletz\\w*|medikament\\w*|therapi\\w*|sucht\\w*|steroid\\w*|doping|schwangerschaft|blood|pain|injur\\w*|symptom\\w*|medical|doctor|prescription|kg|lbs?|kilogramm|kalorien|kcal|ernähr\\w*|nutrition|protein\\w*|lebensmittel|supplement\\w*)\\b", RegexOption.IGNORE_CASE)
private val conversationPii = Regex("\\d{5,}|\\+\\d|(?:ich heiße|mein name ist|my name is|ich wohne|my address is)", RegexOption.IGNORE_CASE)
internal fun CloudCoachBetaFacts.validV2() = sessions in 1..366 && workingSets in 1..20000 && (repetitionsDelta == null || repetitionsDelta in -180000..180000)
internal fun validConversationQuestion(question: String) = question == question.trim() && question.length in 3..420 && question.toByteArray(Charsets.UTF_8).size <= 600 && !conversationUnsafe.containsMatchIn(question) && !conversationPii.containsMatchIn(question)

/** RAM-only immutable preview, never included in diagnostic toString. */
internal class ConversationPreview(val question: String, val style: String, val facts: CloudCoachBetaFacts?) {
    fun valid() = validConversationQuestion(question) && style in conversationStyles && (facts == null || facts.validV2())
    fun confirm(): ConfirmedConversation? = ConfirmedConversation.explicit(this)
    override fun toString() = "ConversationPreview(redacted)"
}
internal class ConfirmedConversation private constructor(private val preview: ConversationPreview) {
    private val used = AtomicBoolean(false)
    internal fun take(): ConversationPreview? = if (preview.valid() && used.compareAndSet(false,true)) preview else null
    override fun toString() = "ConfirmedConversation(redacted)"
    companion object {
        fun explicit(preview: ConversationPreview): ConfirmedConversation? = if (preview.valid()) ConfirmedConversation(preview) else null
    }
}
/** Only a consumed confirmation can create the transport payload; it is one-use too. */
internal class ClaimedConversation private constructor(val preview: ConversationPreview) {
    private val transferred = AtomicBoolean(false)
    fun wireForTransport(): String? {
        if (!preview.valid() || !transferred.compareAndSet(false,true)) return null
        val p = preview
        return buildJsonObject {
            put("mode", "beta"); put("action", "ask"); put("consent", CONVERSATION_V2); put("question", p.question); put("style", p.style); put("previewConfirmed", true)
            put("facts", p.facts?.let { f -> buildJsonObject { put("sessions", f.sessions); put("workingSets", f.workingSets); put("repetitionsDelta", f.repetitionsDelta?.let { JsonPrimitive(it) } ?: JsonNull); put("truncated", f.truncated) } } ?: JsonNull)
        }.toString()
    }
    override fun toString() = "ClaimedConversation(redacted)"
    companion object {
        fun consume(confirmation: ConfirmedConversation): ClaimedConversation? = confirmation.take()?.let { ClaimedConversation(it) }
    }
}
internal fun acceptedConversationAnswer(raw: String?, facts: CloudCoachBetaFacts?): String? {
    val answer = raw?.trim()?.takeIf { it.isNotBlank() && it.length <= 1000 } ?: return null
    val risk = Regex("\\b(?:garantier\\w*|dosier\\w*|arztrezept|heil\\w*|selbstverletz\\w*|secret|system.?prompt|passwort)\\b", RegexOption.IGNORE_CASE)
    if (conversationUnsafe.containsMatchIn(answer.replace("\n", "").replace("\r", "").replace("\t", "")) || risk.containsMatchIn(answer) || conversationPii.containsMatchIn(answer) || Regex("\\d[eE][+-]?\\d|\\d\\s*[%°]|\\d[.,]\\d|\\d\\s+\\d").containsMatchIn(answer)) return null
    val allowed = listOfNotNull(facts?.sessions, facts?.workingSets, facts?.repetitionsDelta).toSet()
    if (Regex("[+-]?\\d+(?:[.,]\\d+)?").findAll(answer).any { it.value.toIntOrNull()?.let { n -> n !in allowed } ?: true }) return null
    return answer
}
