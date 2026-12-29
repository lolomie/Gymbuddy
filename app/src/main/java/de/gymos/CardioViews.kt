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
internal fun cardioKm(meters: Int): String = cardioDisplayKm(meters.toLong(), Locale.GERMANY)
/** Retain legacy German display exactly, including millimetre precision; never round or group input. */
internal fun cardioDisplayKm(meters: Long, locale: Locale): String = BigDecimal.valueOf(meters, 3)
    .stripTrailingZeros().toPlainString().let { if (locale.language == "en") it else it.replace('.', ',') }
private val cardioDateFormat = DateTimeFormatter.ofPattern("dd.MM.yyyy", Locale.GERMAN)
internal fun cardioDisplayDate(date: LocalDate, locale: Locale): String =
    if (locale.language == "en") workoutDateText(date, locale) else date.format(cardioDateFormat)

private fun GymUiStrings.cardioModalityText(type: CardioModality?): String = text(when (type) {
    CardioModality.WALK -> R.string.cardio_modality_walk
    CardioModality.RUN -> R.string.cardio_modality_run
    CardioModality.CYCLE -> R.string.cardio_modality_cycle
    CardioModality.ELLIPTICAL -> R.string.cardio_modality_elliptical
    CardioModality.ROW -> R.string.cardio_modality_row
    CardioModality.SWIM -> R.string.cardio_modality_swim
    CardioModality.STAIRS -> R.string.cardio_modality_stairs
    CardioModality.OTHER -> R.string.cardio_modality_other
    null -> R.string.cardio_modality_fallback
})

@Composable
internal fun CardioQuickEntry(stats: Analysis, vm: GymViewModel) {
    val ui = gymSharedStrings()
    var editing by rememberSaveable { mutableStateOf(false) }
    val today = stats.data.cardio.filter { it.day == stats.today.toEpochDay() }
    Route(ui.text(R.string.cardio_capture), if (today.isEmpty()) ui.text(R.string.cardio_quick_empty)
        else ui.text(R.string.cardio_today_total, today.sumOf { it.minutes.toLong() })) { editing = true }
    if (editing) CardioEditor(stats, vm, close = { editing = false })
}

@Composable
internal fun CardioHistoryEntry(stats: Analysis, vm: GymViewModel) {
    val ui = gymSharedStrings()
    var open by rememberSaveable { mutableStateOf(false) }
    val week = stats.data.cardio.filter { it.day in stats.week.toEpochDay()..stats.today.toEpochDay() }
    Route(ui.text(R.string.cardio_history), if (stats.data.cardio.isEmpty()) ui.text(R.string.cardio_history_empty_detail)
        else ui.text(R.string.cardio_week_total, week.sumOf { it.minutes.toLong() })) { open = true }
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
    val locale = gymSharedPresentationLocale()
    val ui = gymSharedStrings()
    val today = stats.today
    val id = rememberSaveable(initial?.id) { initial?.id ?: uid() }
    var dateString by rememberSaveable(initial?.id) { mutableStateOf(LocalDate.ofEpochDay(initial?.day ?: today.toEpochDay()).toString()) }
    var modalityKey by rememberSaveable(initial?.id) { mutableStateOf(initial?.modality.orEmpty()) }
    var minutes by rememberSaveable(initial?.id) { mutableStateOf(initial?.minutes?.toString().orEmpty()) }
    var distance by rememberSaveable(initial?.id) { mutableStateOf(initial?.distanceMeters?.let { cardioDisplayKm(it.toLong(), locale) }.orEmpty()) }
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
    Sheet(ui.text(if (initial == null) R.string.cardio_capture else R.string.cardio_edit), { if (!saving) close() }) {
        Label(ui.text(R.string.cardio_activity_label))
        Heading(ui.text(R.string.cardio_activity_heading), 24)
        val dateLabel = cardioDisplayDate(date, locale)
        Route(ui.text(R.string.cardio_date), if (date == today) ui.text(R.string.cardio_date_today, dateLabel) else dateLabel) {
            if (!saving) DatePickerDialog(context, if (stats.data.light) R.style.GymPickerLight else R.style.GymPickerDark,
                { _, year, month, day -> dateString = LocalDate.of(year, month + 1, day).toString() }, date.year, date.monthValue - 1, date.dayOfMonth)
                .apply { datePicker.minDate = 0; datePicker.maxDate = vm.store.clock.millis() }.show()
        }
        if (today.toEpochDay() > 0) TextButton(onClick = { dateString = (if (date == today.minusDays(1)) today else today.minusDays(1)).toString() }, enabled = !saving) {
            Text(ui.text(if (date == today.minusDays(1)) R.string.cardio_choose_today else R.string.cardio_choose_yesterday))
        }
        Label(ui.text(R.string.cardio_modality))
        Box {
            val modalityLabel = if (modality == null) ui.text(R.string.cardio_choose_modality) else ui.cardioModalityText(modality)
            Action(ui.text(R.string.cardio_dropdown, modalityLabel)) { if (!saving) choosing = true }
            DropdownMenu(choosing, { choosing = false }) {
                CardioModality.entries.forEach { type ->
                    DropdownMenuItem(text = { Text(ui.cardioModalityText(type)) }, onClick = {
                        modalityKey = type.key
                        if (!type.usesDistance) distance = ""
                        choosing = false
                    }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        CardioNumberField(ui.text(R.string.cardio_duration), minutes) { minutes = it }
        if (minutes.isNotBlank() && minutes.toIntOrNull()?.let { it in 1..1440 } != true) Hint(ui.text(R.string.cardio_duration_invalid))
        if (modality?.usesDistance == true) {
            CardioNumberField(ui.text(R.string.cardio_distance_optional), distance, decimal = true) { distance = it }
            if (!distanceValid) Hint(ui.text(R.string.cardio_distance_invalid))
            // Derived from user-entered measurements only; no estimates or wearable data.
            if (parsedDistance != null && minutes.toIntOrNull()?.let { it in 1..1440 } == true && modality in setOf(CardioModality.CYCLE,CardioModality.WALK,CardioModality.RUN)) {
                val speed = parsedDistance.toDouble() * 0.06 / minutes.toInt()
                if (speed.isFinite()) {
                    val speedLabel = if (locale.language == "en") workoutDecimalText(speed, locale) ?: speed.fmt() else speed.fmt()
                    Hint(ui.text(R.string.cardio_speed, speedLabel))
                }
            }
        }
        TrainingDisclosure(ui.text(R.string.cardio_more), ui.text(R.string.cardio_more_detail), more) { more = it }
        if (more) {
            CardioNumberField(ui.text(R.string.cardio_intensity_optional), intensity) { intensity = it }
            Hint(ui.text(R.string.cardio_intensity_explanation))
            if (!intensityValid) Hint(ui.text(R.string.cardio_intensity_invalid))
            OutlinedTextField(note, { input -> note = input.take(500).filter { it == '\n' || !Character.isISOControl(it) } },
                Modifier.fillMaxWidth(), label = { Text(ui.text(R.string.cardio_note_optional)) }, minLines = 2, maxLines = 4, shape = rounded)
        }
        Hint(ui.text(R.string.cardio_local_only))
        Primary(ui.text(if (initial == null) R.string.cardio_save else R.string.cardio_save_changes), valid && !saving) {
            val row = candidate ?: return@Primary
            saving = true
            vm.runAction({ saving = false; close() }) { try { saveCardio(row) } finally { saving = false } }
        }
        if (initial != null && !saving) Confirm(ui.text(R.string.cardio_delete), ui.text(R.string.cardio_delete_question)) {
            saving = true
            vm.runAction({ saving = false; close() }) { try { deleteCardio(initial.id) } finally { saving = false } }
        }
    }
}

@Composable
private fun CardioHistory(stats: Analysis, vm: GymViewModel, close: () -> Unit) {
    val locale = gymSharedPresentationLocale()
    val ui = gymSharedStrings()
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
    Sheet(ui.text(R.string.cardio_history), close) {
        Label(ui.text(R.string.cardio_endurance))
        // The saved state keys stay German canonical values, never localized display labels.
        val periods = listOf("Diese Woche" to ui.text(R.string.cardio_period_week),
            "30 Tage" to ui.text(R.string.cardio_period_30), "Alle" to ui.text(R.string.cardio_period_all))
        WrappedChoices(periods.map { it.second }, periods.firstOrNull { it.first == period }?.second ?: periods.last().second) { label ->
            period = periods.firstOrNull { it.second == label }?.first ?: period
        }
        Text(ui.text(R.string.cardio_minutes, rows.sumOf { it.minutes.toLong() }), color = Accent, fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.Black)
        Hint(ui.plural(R.plurals.cardio_count_summary, rows.size, rows.size))
        Primary(ui.text(R.string.cardio_capture)) { create = true }
        if (rows.isEmpty()) Hint(ui.text(R.string.cardio_period_empty))
        if (rows.isNotEmpty()) {
            TrainingDisclosure(ui.text(R.string.cardio_stats), ui.text(R.string.cardio_stats_detail), summaryOpen) { summaryOpen = it }
            if (summaryOpen) rows.groupBy { it.modality }.forEach { (key, group) ->
                val type = CardioModality.entries.firstOrNull { it.key == key }
                val measured = group.mapNotNull { it.distanceMeters }
                Heading(ui.cardioModalityText(type), 17)
                Hint(ui.plural(R.plurals.cardio_group_summary, group.size, group.sumOf { it.minutes.toLong() }, group.size))
                if (type?.usesDistance == true) Hint(if (measured.isEmpty()) ui.text(R.string.cardio_distance_not_recorded) else
                    ui.text(R.string.cardio_distance_logged, cardioDisplayKm(measured.sumOf { it.toLong() }, locale), measured.size, group.size))
            }
        }
        rows.take(count).groupBy { it.day }.forEach { (day, entries) ->
            Heading(cardioDisplayDate(LocalDate.ofEpochDay(day), locale), 18)
            entries.forEach { row ->
                val name = ui.cardioModalityText(CardioModality.entries.firstOrNull { it.key == row.modality })
                val details = mutableListOf(ui.text(R.string.cardio_minutes, row.minutes))
                if (row.distanceMeters != null) details.add(ui.text(R.string.cardio_km, cardioDisplayKm(row.distanceMeters.toLong(), locale)))
                if (row.intensity != null) details.add(ui.text(R.string.cardio_rpe, row.intensity))
                Route(name, details.joinToString(" · ")) { editId = row.id }
            }
        }
        if (count < rows.size) Action(ui.text(R.string.cardio_load_more)) { count += 20 }
    }
}
