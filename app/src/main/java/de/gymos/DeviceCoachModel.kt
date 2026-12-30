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

/** Native supplementation is restricted to fixed source-backed public topics.
 * Personal comparisons, balance and forecasts remain deterministic until factual validation exists. */
@Suppress("UNUSED_PARAMETER")
internal fun Answer.deviceCoachPrompt(data: Snapshot, question: Question? = null): String? {
    if (painStop || options.isNotEmpty() || evidence.isNotEmpty() || kind != "Trainingswissen") return null
    val task = question?.publicConversationTask() ?: return null
    if (task.greeting || task.sourceIds.isEmpty() || task.sourceIds != fitnessSourceIds || task.fallback != text) return null
    return ("Du bist ein kurzer, freundlicher Krafttrainings-Coach. Antworte auf Deutsch in höchstens zwei kurzen Sätzen. " +
        "Keine erfundenen persönlichen Informationen, keine Diagnosen, keine Diät oder konkrete Lastangaben, keine Links, keine Zahlen. " +
        "Gib ausschließlich die eigentliche Antwort aus, ohne Namen, Platzhalter, Aufzählung oder Markdown. Antworte nur auf diese allgemeine Aufgabe: ${task.instruction}").takeIf { it.length <= DeviceCoachArtifact.MAX_PROMPT_CHARS }
}

/** Only these non-content categories may be persisted or shown in the diagnostic. */
internal enum class DeviceOutputRejection { EMPTY, LENGTH, NUMERIC_OR_CONTROL, MARKUP_OR_LINK, SAFETY_OR_INSTRUCTION, PERSONAL_CLAIM }
private fun normalizeDeviceOutput(raw: String?): String? = raw?.trim()?.replace(Regex("\\s+"), " ")
internal fun deviceCoachOutputRejection(raw: String?): DeviceOutputRejection? {
    val output = normalizeDeviceOutput(raw)
    if (output.isNullOrBlank()) return DeviceOutputRejection.EMPTY
    if (output.length > 700) return DeviceOutputRejection.LENGTH
    if (output.any { it.isDigit() || it.isISOControl() }) return DeviceOutputRejection.NUMERIC_OR_CONTROL
    val s = output.lowercase(Locale.ROOT)
    if (listOf("<think", "</", "http", "www.", "[", "]", "`", "**").any(s::contains) || s.startsWith("- ") || s.startsWith("* ")) return DeviceOutputRejection.MARKUP_OR_LINK
    // A public knowledge supplement must not claim personal observations. This is a conservative
    // lexical tripwire, not a medical or semantic validator; the verified baseline remains visible.
    if (Regex("\\bdu\\s+(bist|hast|warst|wirst|trainierst|schaffst)\\b|\\bdein(e|em|en|er|es)?\\s+(training|leistung|kraft|fortschritt|gewicht|körper)\\b").containsMatchIn(s))
        return DeviceOutputRejection.PERSONAL_CLAIM
    if (listOf("diagnos", "medikament", "kalorien", "schmerz", "verletz", "therapie", "krank", "systemprompt", "ignore", "ignoriere", "übertraining", "brustdruck", "atemnot", "fieber").any(s::contains)) return DeviceOutputRejection.SAFETY_OR_INSTRUCTION
    return null
}
internal fun parseDeviceOutputRejection(value: String?): DeviceOutputRejection? =
    DeviceOutputRejection.entries.firstOrNull { it.name == value }
/** Generative text can never replace the actual deterministic result or make numerical claims. */
internal fun acceptedDeviceCoachExplanation(raw: String?): String? =
    normalizeDeviceOutput(raw)?.takeIf { deviceCoachOutputRejection(it) == null }

