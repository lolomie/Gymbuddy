package de.gymos

import java.util.Locale

private val publicTopicCharacters = Regex("^[\\p{L}\\p{M} -]+[?!.]?$")
private val publicTopicQuestion = Regex("^(?:was ist|was bedeutet|was bringt|wie funktioniert|wozu dient|erkläre|erklär|warum ist) (?:(?:der|die|das|ein|eine) )?(.+)$")
private val publicGrowthQuestion = Regex(
    "^(?:wie baut man (?:(?:schneller|scheller|effektiv|langfristig) )?(?:muskel|muskeln|muskulatur) auf|" +
    "wie kann man (?:(?:schneller|scheller|effektiv|langfristig) )?(?:muskel|muskeln|muskulatur) aufbauen|" +
    "wie wachsen (?:muskel|muskeln|muskulatur)|was hilft beim muskelaufbau)$"
)

/** Closed, local topic recognition. No arbitrary sentence fragments, fuzzy/personal or multi-topic matching. */
internal fun recognizeOnlineKnowledgeTopic(raw: String): OnlineKnowledgeTopic? {
    if (raw.length !in 1..220) return null
    if (raw.any { Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt() }) return null
    val question = raw.trim().lowercase(Locale.ROOT).replace(Regex(" +"), " ")
    if (!publicTopicCharacters.matches(question)) return null
    val s = question.trimEnd('?', '!', '.')
    if (s.isBlank()) return null
    val subject = publicTopicQuestion.matchEntire(s)?.groupValues?.get(1) ?: s
    val direct = OnlineKnowledgeTopic.entries.filter { option ->
        val editorial = option.editorial
        subject in editorial.aliases || subject == editorial.label.lowercase(Locale.ROOT)
    }
    val growth = publicGrowthQuestion.matches(s)
    val candidate = when {
        direct.size == 1 && !growth -> direct.single()
        direct.isEmpty() && growth -> OnlineKnowledgeTopic.HYPERTROPHY
        else -> return null
    }
    // Existing strict public-topic guard must agree, including exact editorial sources.
    val guarded = if (subject == s && !growth) "was bedeutet $subject" else s
    if (NutritionKnowledge.route(guarded) != NutritionRoute.NOT_NUTRITION) return null
    val task = Question(guarded).publicConversationTask() ?: return null
    return candidate.takeIf { !task.greeting && task.fallback == it.editorial.answer && task.sourceIds == it.editorial.sourceIds }
}
