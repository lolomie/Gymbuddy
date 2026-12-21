package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.*
import java.time.*
import java.util.Locale
import kotlin.math.*

@Composable
fun Trend(points: List<Point>, estimate: Point?, unit: String) {
    if (points.isEmpty()) return
    val accent = Accent
    val future =
        if (MaterialTheme.colorScheme.background == Ink) Color(0xFFA8B8FF) else Color(0xFF334594)
    var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
    val values = points + listOfNotNull(estimate)
    val low = values.minOf { it.y }
    val line = Line
    val spread = (values.maxOf { it.y } - low).coerceAtLeast(.1)
    Canvas(
        Modifier.fillMaxWidth().height(116.dp).padding(10.dp).pointerInput(values) {
            detectTapGestures { p ->
                selected =
                    (p.x / size.width.coerceAtLeast(1) * values.lastIndex)
                        .roundToInt()
                        .coerceIn(values.indices)
            }
        }
    ) {
        fun at(i: Int) =
            Offset(
                size.width * i / max(1, values.lastIndex),
                size.height * (1 - ((values[i].y - low) / spread).toFloat()),
            )
        repeat(4) { i ->
            val y = size.height * i / 3f
            drawLine(line, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        values.indices.forEach { i ->
            val scenario = i >= points.size
            val color = if (scenario) future else accent
            if (i > 0)
                drawLine(
                    color,
                    at(i - 1),
                    at(i),
                    2.dp.toPx(),
                    pathEffect =
                        if (scenario) PathEffect.dashPathEffect(floatArrayOf(12f, 8f)) else null,
                )
            if (i == selected) drawCircle(color.copy(alpha = .2f), 10.dp.toPx(), at(i))
            drawCircle(color, if (i == selected) 6.dp.toPx() else 4.dp.toPx(), at(i))
        }
    }
    Row(Modifier.horizontalScroll(rememberScrollState())) {
        values.forEachIndexed { i, p -> TextButton({ selected = i }) { Text(p.label) } }
    }
    values.getOrNull(selected)?.let {
        Text(it.label + " · " + it.y.fmt() + " " + unit + " · " + it.info)
    }
    if (estimate != null)
        Text("Punkte · gemessen   /   gestrichelt · experimenteller Ausblick", color = future)
    var table by remember { mutableStateOf(false) }
    TextButton({ table = !table }) { Text("Datentabelle") }
    if (table) values.forEach { Text(it.label + " · " + it.y.fmt() + " " + unit + " · " + it.info) }
}

@Composable
fun BodyTrend(data: Snapshot, today: LocalDate) {
    val weeks = data.means(today)
    if (weeks.isEmpty()) {
        Hint("Das erste Wochenmittel erscheint nach dem Sonntag.")
        return
    }
    val recent = weeks.takeLast(4)
    val last = recent.last()
    val previous = recent.dropLast(1).lastOrNull()
    val forecast = weightForecast(recent, today.monday(), data.phase)
    fun kg(value: Double) = String.format(Locale.GERMANY, "%.1f", value / 1000)
    Panel {
        Label("Gewicht · Wochenmittel")
        Heading(kg(last.grams) + " kg", 36)
        Hint("Woche ab " + last.monday.short() + " · " + last.days + " Messtage")
        if (
            previous != null &&
                previous.days >= 3 &&
                last.days >= 3 &&
                previous.monday.plusWeeks(1) == last.monday
        ) {
            Text(kg(last.grams - previous.grams) + " kg zur Vorwoche")
        }
        Trend(
            recent.map {
                val week = it.monday
                val dates =
                    data.weights
                        .filter { w -> w.day.calendar().monday() == week }
                        .sortedBy { w -> w.day }
                        .joinToString { w ->
                            w.day.calendar().short() + " · " + w.grams.kgText() + " kg"
                        }
                Point(week.short(), kg(it.grams).decimal()!!, "${it.days} Messtage · " + dates)
            },
            forecast?.let {
                Point("Ausblick", kg(it.next).decimal()!!, "Bei gleichbleibendem Trend")
            },
            "kg",
        )
        when {
            forecast != null ->
                Text(
                    "Falls der Trend anhält · ca. " +
                        kg(forecast.next) +
                        " kg. Grundlage ist die mittlere der drei sortierten Wochenänderungen."
                )
            data.phase?.targetGrams?.let { last.grams <= it && last.days >= 3 } == true ->
                Hint("Dein letztes Wochenmittel liegt im Zielbereich.")
            recent.size < 4 ||
                recent.any { it.days < 3 } ||
                recent.map { it.monday } != (4L downTo 1L).map { today.monday().minusWeeks(it) } ->
                Hint(
                    "Für den Ausblick braucht es vier abgeschlossene Wochen mit je drei Messtagen."
                )
            data.phase == null || data.phase!!.since > recent.first().monday.toEpochDay() ->
                Hint("Für den Ausblick fehlen vier Wochen mit demselben Ziel.")
            else -> Hint("Der Verlauf schwankt. Hier siehst du die bisherigen Messwerte.")
        }
    }
}

@Composable
fun ForceTrend(stats: Analysis, id: String) {
    val latest = stats.efforts.lastOrNull { it.exercise == id } ?: return
    val attempts = stats.series(id, latest.session.day)
    val rows = attempts.takeLast(4)
    if (rows.isEmpty()) return
    val forecast = strengthForecast(rows, stats.zone)
    Panel {
        Label(stats.data.exercise(id).label)
        val last = rows.last()
        if (last.sets.isEmpty()) {
            Hint("Für diesen Vergleich fehlen normale Arbeitssätze.")
            return@Panel
        }
        Heading("${last.reps.sum()} Wdh.", 38)
        Hint(last.sets.joinToString { it.performance })
        val comparable =
            rows.takeLastWhile { it.complete && it.load == last.load && it.goal == last.goal }
        Trend(
            comparable.map {
                Point(
                    it.session.start.date(stats.zone).short(),
                    it.reps.sum().toDouble(),
                    it.sets.joinToString { s -> s.performance },
                )
            },
            forecast?.let { Point("Ausblick", it.next, "Bei gleichbleibender Last") },
            "Wdh.",
        )
        when {
            last.complete && last.reps.all { it >= last.goal.high } ->
                Hint("Obergrenze erreicht. Prüfe Last und Reserve im Rückblick.")
            forecast == null ->
                Hint(
                    "Für eine Spanne braucht es vier gleichartige Einheiten mit Reserve, kurzen Abständen und gleichmäßiger Entwicklung."
                )
            forecast.next == forecast.last -> Text("Bei gleicher Last etwa wie zuletzt.")
            else ->
                Text(
                    "Bei gleicher Last etwa ${min(forecast.last,forecast.next).fmt()}–${max(forecast.last,forecast.next).fmt()} Wdh. · mittlere Änderung aus drei Vergleichen."
                )
        }
    }
}

@Composable
fun TimePreview(stats: Analysis, vm: GymViewModel, close: () -> Unit) {
    val data = stats.data
    val slots = stats.timeSlots()
    val available = data.profile?.availableDays().orEmpty()
    val budget = data.profile?.budget ?: 0
    val total = slots.weekMinutes()
    Sheet("Nächste Woche", close) {
        Label(stats.week.plusWeeks(1).short() + " · Szenario")
        Title("Zeitplan")
        Text("${slots.size} Termine geplant")
        if (available.isNotEmpty())
            Hint(
                "Wenn alle verfügbaren Termine stattfinden · ${slots.availableCount(available)} von ${slots.size}"
            )
        if (total != null)
            Text(
                "Bei Wiederholung der letzten vollständigen Einheiten · ${total/60} Std. ${total%60} Min."
            )
        else Hint("Für eine Gesamtdauer fehlen vollständige Einheiten mit gleichem Umfang.")
        if (budget > 0) {
            Text("Dein Zeitbudget · $budget Min.")
            if (total != null)
                Hint(
                    when {
                        total > budget -> "${total-budget} Minuten über deinem Budget."
                        total == budget.toLong() -> "Dein Zeitbudget passt genau."
                        else -> "${budget-total} Minuten bleiben frei."
                    }
                )
        }
        slots.forEach { slot ->
            Panel {
                Heading(weekdays[slot.day.weekday - 1] + " · " + slot.day.name)
                Hint(
                    when (slot.minutes.size) {
                        0 -> "Planwert · ca. ${slot.estimate} Min."
                        1 -> "Zuletzt · ${slot.minutes.first()} Min."
                        else ->
                            "Bei gleichem Umfang ca. ${slot.minutes.min()}–${slot.minutes.max()} Min."
                    }
                )
                slot.samples.forEachIndexed { i, s ->
                    var evidence by remember(s.id) { mutableStateOf(false) }
                    TextButton({ evidence = true }) {
                        Text(s.start.date(stats.zone).short() + " · " + slot.minutes[i] + " Min. ›")
                    }
                    if (evidence) Evidence(stats, s) { evidence = false }
                }
                ShortVersion(slot, stats, vm, close, total)
            }
        }
    }
}

@Composable
fun ShortVersion(
    slot: TimeSlot,
    stats: Analysis,
    vm: GymViewModel,
    close: () -> Unit,
    total: Long? = null,
) {
    val data = stats.data
    val short = slot.short(data.phase?.focus)
    var show by remember { mutableStateOf(false) }
    if (short.isNotEmpty() && data.live == null) {
        Action("Heute nur 25 Minuten?") { show = !show }
        if (show) {
            val duration = short.sumOf { it.goal.minutes() }
            Text("Planwert · ca. $duration Min. mit allen Satzpausen")
            short.forEach {
                Text(data.exercise(it.exercise).name + " · " + it.goal.count + " Sätze")
            }
            Hint(
                "Entfällt · " +
                    (slot.items - short.toSet()).joinToString { data.exercise(it.exercise).name }
            )
            if (total != null)
                Hint("Woche mit 25-Minuten-Fenster · ${total-slot.minutes.first()+25} Min.")
            Primary("Kurzversion jetzt starten") {
                vm.runAction(close) { start(slot.day, selection = short.map { it.id }) }
            }
        }
    }
}
