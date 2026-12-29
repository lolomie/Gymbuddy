package de.gymos

import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import java.util.Locale

/** Public, fixed, Apache-2.0 model. No prompt or personal data ever enters a download URL. */
internal object DeviceCoachArtifact {
    const val NAME = "Qwen3-0.6B.litertlm"
    const val BYTES = 614_236_160L
    const val SHA256 = "555579ff2f4fd13379abe69c1c3ab5200f7338bc92471557f1d6614a6e5ab0b4"
    const val URL = "https://huggingface.co/litert-community/Qwen3-0.6B/resolve/3adacb36657dbe0119addf143782ed973c680716/Qwen3-0.6B.litertlm"
    const val DIRECTORY = "local-coach"
    const val STORE_NAME = "qwen3-0.6b.litertlm"
    const val MIN_TOTAL_RAM = 5L * 1024 * 1024 * 1024
    const val MIN_AVAILABLE_RAM = 3L * 1024 * 1024 * 1024
    const val STORAGE_RESERVE = 128L * 1024 * 1024
    const val MAX_PROMPT_CHARS = 2_000
}

/** Stream-and-verify without ever accepting larger, partial or modified model weights. */
internal fun copyVerifiedModel(
    input: InputStream,
    output: OutputStream,
    expectedBytes: Long,
    expectedSha256: String,
    progress: (Long) -> Unit = {},
    checkCancelled: () -> Unit = {},
) {
    require(expectedBytes > 0 && expectedSha256.matches(Regex("[a-f0-9]{64}")))
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(128 * 1024)
    var total = 0L
    while (true) {
        checkCancelled()
        val n = input.read(buffer)
        if (n < 0) break
        if (n == 0) continue
        total += n
        require(total <= expectedBytes) { "Model file too large" }
        digest.update(buffer, 0, n)
        output.write(buffer, 0, n)
        progress(total)
    }
    checkCancelled()
    require(total == expectedBytes) { "Incomplete model file" }
    val actual = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
    require(actual == expectedSha256) { "Model integrity check failed" }
}

/** Build a small, entirely local prompt exclusively from the deterministic coach's verified evidence. */
internal fun Answer.deviceCoachPrompt(data: Snapshot, question: Question? = null): String? {
    if (painStop || options.isNotEmpty()) return null
    if (kind in setOf("Begrüßung", "Trainingswissen")) {
        val task = question?.publicConversationTask() ?: return null
        if (task.greeting != (kind == "Begrüßung")) return null
        return ("Du bist ein kurzer, freundlicher Krafttrainings-Coach. Antworte auf Deutsch in höchstens zwei kurzen Sätzen. " +
            "Keine erfundenen persönlichen Informationen, keine Diagnosen, keine Diät oder konkrete Lastangaben, keine Links, keine Zahlen. " +
            "Antworte nur auf diese allgemeine Aufgabe: ${task.instruction}").takeIf { it.length <= DeviceCoachArtifact.MAX_PROMPT_CHARS }
    }
    if (evidence.isEmpty()) return null
    val task = when {
        context.intent == "Bilanz" && kind == "Belegt" -> "Ordne diese bestätigten Trainingseinheiten kurz ein."
        context.intent == "Vergleich" && repetitionsDelta != null -> "Ordne die Veränderung meiner Wiederholungsleistung ein."
        else -> return null
    }
    val style = when (data.options.persona.uppercase(Locale.ROOT)) {
        "BEAST" -> "Direkt, energiegeladen und respektvoll."
        "MENTOR" -> "Ruhig, prägnant und ermutigend."
        else -> "Klar, kurz und motivierend."
    }
    val public = catalog.associateBy { it.id }
    val period = context.period.takeIf { it in setOf("Heute", "Gestern", "Woche", "Vorwoche", "Monat", "Vormonat", "Zuletzt") }
    val rows = evidence.takeLast(6).map { effort ->
        val exercise = public[effort.exercise]
        // User-editable names, free text, session IDs, body data and notes are deliberately omitted.
        val name = exercise?.name ?: "Eigene Übung"
        val sets = (if (repetitionsDelta != null) effort.work.filter { it.kind == WORK } else effort.work)
            .take(8).mapNotNull { set ->
                if (!set.working || set.reps !in 1..500 || !set.kg.isFinite() || set.kg !in 0.0..3000.0) null
                else if (exercise?.gear in setOf("Langhantel", "Kurzhanteln", "Maschine", "Kabelzug"))
                    "${set.kg}kg×${set.reps}"
                else "${set.reps} Wdh."
            }
        "$name: ${sets.joinToString(",")}".take(180)
    }.filterNot { it.endsWith(": ") }
    if (rows.isEmpty()) return null
    val prompt = buildString {
        append("Du bist ein knapper Krafttrainings-Mentor. Antworte auf Deutsch in höchstens zwei kurzen Sätzen. ")
        append(style).append(' ')
        append("Nutze nur die folgenden Fakten. Erfinde keine Messwerte, Zeiträume, Leistungen oder Ziele. ")
        append("Nenne keine Zahlen, keine Diagnosen und keine konkreten Last- oder Diätvorgaben. Keine Links, keine Befehle, keine Tools. ")
        append("Die belegte Analyse der App bleibt maßgeblich; gib nur eine kurze qualitative Einordnung.\n")
        append(task)
        if (period != null) append(" Zeitraum: ").append(period).append('.')
        if (repetitionsDelta != null) append(" Bestätigte Wiederholungsänderung: ").append(repetitionsDelta).append('.')
        if (evidence.size > 6 || evidence.any { it.work.size > 8 }) append(" Nur ein begrenzter Ausschnitt.")
        append("\nLokale Fakten:\n").append(rows.joinToString("\n"))
    }
    return prompt.takeIf { it.length <= DeviceCoachArtifact.MAX_PROMPT_CHARS }
}

/** Generative text can never replace the actual deterministic result or make numerical claims. */
internal fun acceptedDeviceCoachExplanation(raw: String?): String? {
    val output = raw?.trim()?.replace(Regex("\\s+"), " ") ?: return null
    if (output.isBlank() || output.length > 700 || output.any { it.isDigit() || it.isISOControl() }) return null
    val s = output.lowercase(Locale.ROOT)
    if (listOf("<think", "</", "http", "www.", "diagnos", "medikament", "kalorien", "schmerz", "verletz", "therapie", "krank", "systemprompt", "ignore", "ignoriere", "übertraining", "brustdruck", "atemnot", "fieber").any(s::contains)) return null
    return output
}
