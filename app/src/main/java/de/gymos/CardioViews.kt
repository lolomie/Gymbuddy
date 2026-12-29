package de.gymos

import android.app.DatePickerDialog
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Optional exact kilometre input, rounded neither up nor down. Empty is unknown. */
internal fun cardioMeters(raw: String): Int? {
    val text = raw.trim().replace(',', '.')
    if (!Regex("(?:[0-9]{1,4}(?:\\.[0-9]{1,3})?|\\.[0-9]{1,3})").matches(text)) return null
    return runCatching { BigDecimal(text).movePointRight(3).intValueExact().takeIf { it in 1..1_000_000 } }.getOrNull()
}
internal fun cardioKm(meters: Int): String = BigDecimal.valueOf(meters.toLong(), 3)
    .stripTrailingZeros().toPlainString().replace('.', ',')
private val cardioDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMAN)

@Composable
internal fun CardioQuickEntry(stats: Analysis, vm: GymViewModel) {
    var editing by rememberSaveable { mutableStateOf(false) }
    val today = stats.data.cardio.filter { it.day == stats.today.toEpochDay() }
    Route("Cardio erfassen", if (today.isEmpty()) "Ausdauer separat protokollieren" else "Heute · ${today.sumOf { it.minutes.toLong() }} Min. erfasst") { editing = true }
    if (editing) CardioEditor(stats, vm, close = { editing = false })
}

@Composable
internal fun CardioHistoryEntry(stats: Analysis, vm: GymViewModel) {
    var open by rememberSaveable { mutableStateOf(false) }
    val week = stats.data.cardio.filter { it.day in stats.week.toEpochDay()..stats.today.toEpochDay() }
    Route("Cardio-Verlauf", if (stats.data.cardio.isEmpty()) "Minuten, Sportart und optionale Distanz" else "Diese Woche · ${week.sumOf { it.minutes.toLong() }} Min.") { open = true }
    if (open) CardioHistory(stats, vm) { open = false }
}

@Composable
private fun CardioNumberField(label: String, value: String, decimal: Boolean = false, change: (String) -> Unit) {
    val pattern = if (decimal) Regex("[0-9]{0,4}([.,][0-9]{0,3})?") else Regex("[0-9]{0,4}")
    OutlinedTextField(value, { if (pattern.matches(it)) change(it) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = if (decimal) KeyboardType.Decimal else KeyboardType.Number), shape = rounded)
}

@Composable
internal fun CardioEditor(stats: Analysis, vm: GymViewModel, initial: CardioSession? = null, close: () -> Unit) {
    val context = LocalContext.current
    val today = stats.today
    val id = rememberSaveable(initial?.id) { initial?.id ?: uid() }
    var dateString by rememberSaveable(initial?.id) { mutableStateOf(LocalDate.ofEpochDay(initial?.day ?: today.toEpochDay()).toString()) }
    var modalityKey by rememberSaveable(initial?.id) { mutableStateOf(initial?.modality.orEmpty()) }
    var minutes by rememberSaveable(initial?.id) { mutableStateOf(initial?.minutes?.toString().orEmpty()) }
    var distance by rememberSaveable(initial?.id) { mutableStateOf(initial?.distanceMeters?.let(::cardioKm).orEmpty()) }
    var intensity by rememberSaveable(initial?.id) { mutableStateOf(initial?.intensity?.toString().orEmpty()) }
    var note by rememberSaveable(initial?.id) { mutableStateOf(initial?.note.orEmpty()) }
    var more by rememberSaveable(initial?.id) { mutableStateOf(initial?.intensity != null || !initial?.note.isNullOrBlank()) }
    var choosing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    val date = LocalDate.parse(dateString)
    val modality = CardioModality.entries.firstOrNull { it.key == modalityKey }
    val parsedDistance = if (modality?.usesDistance == true) cardioMeters(distance) else null
    val parsedIntensity = intensity.toIntOrNull()
    val candidate = modality?.let { type -> CardioSession(date.toEpochDay(), type.key, minutes.toIntOrNull() ?: 0,
        parsedDistance, parsedIntensity, note, id) }
    val distanceValid = modality?.usesDistance != true || distance.isBlank() || parsedDistance != null
    val intensityValid = intensity.isBlank() || (parsedIntensity != null && parsedIntensity in 1..10)
    val valid = candidate?.valid(today) == true && distanceValid && intensityValid
    Sheet(if (initial == null) "Cardio erfassen" else "Cardio bearbeiten", { if (!saving) close() }) {
        Label("Deine Ausdauereinheit")
        Heading("Was hast du gemacht?", 24)
        Route("Datum", (if (date == today) "Heute · " else "") + date.format(cardioDateFormat)) {
            if (!saving) DatePickerDialog(context, if (stats.data.light) R.style.GymPickerLight else R.style.GymPickerDark,
                { _, year, month, day -> dateString = LocalDate.of(year, month + 1, day).toString() }, date.year, date.monthValue - 1, date.dayOfMonth)
                .apply { datePicker.minDate = 0; datePicker.maxDate = vm.store.clock.millis() }.show()
        }
        if (today.toEpochDay() > 0) TextButton(onClick = { dateString = (if (date == today.minusDays(1)) today else today.minusDays(1)).toString() }, enabled = !saving) {
            Text(if (date == today.minusDays(1)) "Heute auswählen" else "Gestern auswählen")
        }
        Label("Sportart")
        Box {
            Action((modality?.label ?: "Sportart auswählen") + " ▾") { if (!saving) choosing = true }
            DropdownMenu(choosing, { choosing = false }) {
                CardioModality.entries.forEach { type ->
                    DropdownMenuItem(text = { Text(type.label) }, onClick = {
                        modalityKey = type.key
                        if (!type.usesDistance) distance = ""
                        choosing = false
                    }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        CardioNumberField("Dauer · Minuten", minutes) { minutes = it }
        if (minutes.isNotBlank() && minutes.toIntOrNull()?.let { it in 1..1440 } != true) Hint("Bitte 1 bis 1.440 Minuten eintragen.")
        if (modality?.usesDistance == true) {
            CardioNumberField("Distanz · km (optional)", distance, decimal = true) { distance = it }
            if (!distanceValid) Hint("Bitte eine Distanz von 0,001 bis 1.000 km eingeben oder das Feld frei lassen.")
            // Derived from user-entered measurements only; no estimates or wearable data.
            if (parsedDistance != null && minutes.toIntOrNull()?.let { it in 1..1440 } == true && modality in setOf(CardioModality.CYCLE,CardioModality.WALK,CardioModality.RUN)) {
                val speed = parsedDistance.toDouble() * 0.06 / minutes.toInt()
                if (speed.isFinite()) Hint("Ø ${speed.fmt()} km/h aus Dauer und Distanz")
            }
        }
        TrainingDisclosure("Weitere Angaben", "Intensität und Notiz · optional", more) { more = it }
        if (more) {
            CardioNumberField("Intensität · 1–10 (optional)", intensity) { intensity = it }
            Hint("Dein persönliches Belastungsgefühl: 1 sehr leicht, 10 sehr anstrengend. Kein gemessener Puls.")
            if (!intensityValid) Hint("Bitte 1 bis 10 eintragen oder frei lassen.")
            OutlinedTextField(note, { input -> note = input.take(500).filter { it == '\n' || !Character.isISOControl(it) } },
                Modifier.fillMaxWidth(), label = { Text("Notiz (optional)") }, minLines = 2, maxLines = 4, shape = rounded)
        }
        Hint("Wird lokal gespeichert. Cardio-Minuten bleiben getrennt von deinen Krafttrainingswerten.")
        Primary(if (initial == null) "Cardio speichern" else "Änderungen speichern", valid && !saving) {
            val row = candidate ?: return@Primary
            saving = true
            vm.runAction({ saving = false; close() }) { try { saveCardio(row) } finally { saving = false } }
        }
        if (initial != null && !saving) Confirm("Eintrag löschen", "Nur diese Cardio-Einheit endgültig löschen?") {
            saving = true
            vm.runAction({ saving = false; close() }) { try { deleteCardio(initial.id) } finally { saving = false } }
        }
    }
}

@Composable
private fun CardioHistory(stats: Analysis, vm: GymViewModel, close: () -> Unit) {
    var create by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var period by rememberSaveable { mutableStateOf("Alle") }
    var summaryOpen by rememberSaveable { mutableStateOf(false) }
    val editing = stats.data.cardio.firstOrNull { it.id == editId }
    if (create || editing != null) {
        CardioEditor(stats, vm, editing) { create = false; editId = null }
        return
    }
    val from = when (period) {
        "Diese Woche" -> stats.week.toEpochDay()
        "30 Tage" -> stats.today.minusDays(29).toEpochDay()
        else -> 0L
    }
    val rows = stats.data.cardio.filter { it.day in from..stats.today.toEpochDay() }
        .sortedWith(compareByDescending<CardioSession> { it.day }.thenBy { it.id })
    var count by rememberSaveable(period) { mutableIntStateOf(20) }
    Sheet("Cardio-Verlauf", close) {
        Label("Ausdauer")
        WrappedChoices(listOf("Diese Woche", "30 Tage", "Alle"), period) { period = it }
        Text("${rows.sumOf { it.minutes.toLong() }} Min.", color = Accent, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black)
        Hint("${rows.size} ${if (rows.size == 1) "Cardio-Einheit" else "Cardio-Einheiten"} · Krafttraining und Rekorde bleiben separat.")
        Primary("Cardio erfassen") { create = true }
        if (rows.isEmpty()) Hint("Für diesen Zeitraum ist noch keine Cardio-Einheit gespeichert.")
        if (rows.isNotEmpty()) {
            TrainingDisclosure("Statistik nach Sportart", "Zeit und erfasste Distanz", summaryOpen) { summaryOpen = it }
            if (summaryOpen) rows.groupBy { it.modality }.forEach { (key, group) ->
                val type = CardioModality.entries.firstOrNull { it.key == key }
                val measured = group.mapNotNull { it.distanceMeters }
                Heading(type?.label ?: "Cardio", 17)
                Hint("${group.sumOf { it.minutes.toLong() }} Min. · ${group.size} ${if (group.size == 1) "Einheit" else "Einheiten"}")
                if (type?.usesDistance == true) Hint(if (measured.isEmpty()) "Distanz nicht erfasst" else
                    BigDecimal.valueOf(measured.sumOf { it.toLong() }, 3).stripTrailingZeros().toPlainString().replace('.', ',') +
                    " km erfasst · ${measured.size} von ${group.size} mit Distanz")
            }
        }
        rows.take(count).groupBy { it.day }.forEach { (day, entries) ->
            Heading(LocalDate.ofEpochDay(day).format(cardioDateFormat), 18)
            entries.forEach { row ->
                val name = CardioModality.entries.firstOrNull { it.key == row.modality }?.label ?: "Cardio"
                val detail = buildList {
                    add("${row.minutes} Min.")
                    row.distanceMeters?.let { add("${cardioKm(it)} km") }
                    row.intensity?.let { add("Belastung $it/10") }
                }.joinToString(" · ")
                Route(name, detail) { editId = row.id }
            }
        }
        if (count < rows.size) Action("Weitere Einheiten laden") { count += 20 }
    }
}
