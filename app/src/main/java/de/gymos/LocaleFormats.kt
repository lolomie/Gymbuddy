package de.gymos

import java.math.BigDecimal
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

// Planned display languages only; no new language is enabled by this foundation.
internal val gymLanguageTags = linkedMapOf(
    "de" to "de-DE", "en" to "en-GB", "sv" to "sv-SE", "fr" to "fr-FR", "es" to "es-ES",
    "nl" to "nl-NL", "it" to "it-IT", "ja" to "ja-JP", "ko" to "ko-KR", "ar" to "ar"
)
/** Resolve only released languages. A supported system locale retains its region/numbering system. */
internal fun gymDisplayLocale(explicit: String?, system: List<Locale>, released: Set<String> = setOf("de")): Locale {
    val default = Locale.GERMANY
    if (explicit != null && explicit != "system") {
        val lang = Locale.forLanguageTag(explicit).language
        return gymLanguageTags[lang]?.takeIf { lang in released }?.let { Locale.forLanguageTag(it) } ?: default
    }
    return system.firstOrNull { it.language in released && it.language in gymLanguageTags } ?: default
}
internal fun workoutDecimalText(value: Double, locale: Locale): String? = if (!value.isFinite()) null else NumberFormat.getNumberInstance(locale).apply {
    minimumFractionDigits = 0; maximumFractionDigits = 2; isGroupingUsed = true
}.format(value)
/** Explicit field input only. Grouping and scientific notation rejected; use locale separator or ASCII dot, at most 2 decimal digits. Never replace schema/wire parser with this. */
internal fun workoutDecimalInput(raw: String, locale: Locale): BigDecimal? {
    if (raw.length !in 1..16 || raw != raw.trim()) return null
    val sep = DecimalFormatSymbols.getInstance(locale).decimalSeparator
    var point = false; var fraction = 0; var integer = 0
    val ascii = buildString {
        for (ch in raw) {
            if (ch == sep || ch == '.') { if (point || integer == 0) return null; point = true; append('.'); continue }
            val digit = Character.digit(ch,10); if (digit < 0) return null
            if (point) { fraction++; if (fraction > 2) return null } else { integer++; if (integer > 8) return null }
            append(('0'.code + digit).toChar())
        }
    }
    if (point && fraction == 0) return null
    return ascii.toBigDecimalOrNull()
}
internal fun workoutDateText(date: LocalDate, locale: Locale): String = date.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
