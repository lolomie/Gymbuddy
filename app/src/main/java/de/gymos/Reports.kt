package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

data class Point(val label: String, val y: Double, val info: String)

@Composable
fun Chart(title: String, unit: String, points: List<Point>, compact: Boolean = false) {
    if (points.isEmpty()) {
        Hint(
            when {
                title.startsWith("1RM") ->
                    "Für die Schätzung fehlen Sätze mit bis zu zwölf Wiederholungen."
                title.startsWith("Persönliche") -> "Noch keine neuen Rekorde in diesem Zeitraum."
                else -> "Für diese Auswahl liegen keine Messwerte vor."
            }
        )
        return
    }
    Panel {
        Label(title)
        var index by remember(points) { mutableIntStateOf(points.lastIndex) }
        val point = points[index]
        val high = points.maxOf { it.y }
        val low = points.minOf { it.y }
        val margin = maxOf(.5, (high - low) * .15)
        val floor = (low - margin).coerceAtLeast(0.0)
        val range = high + margin - floor
        var tapped by remember(points) { mutableStateOf(false) }
        Text(
            point.y.fmt() + " " + unit,
            fontSize = 36.sp,
            lineHeight = 40.sp,
            color = Accent,
            fontWeight = androidx.compose.ui.text.font.FontWeight.Black,
        )
        Hint(point.label)
        val accent = Accent
        val muted = Muted
        val scroll = rememberLazyListState()
        LaunchedEffect(points) { scroll.scrollToItem(points.lastIndex) }
        LazyRow(Modifier.fillMaxWidth(), state = scroll) {
            itemsIndexed(points) { i, p ->
                Column(
                    Modifier.width(88.dp).semantics(mergeDescendants = true) {
                        contentDescription = "${p.label}, ${p.y.fmt()} $unit. ${p.info}"
                        selected = index == i
                    }.clickable(role = Role.Button, onClickLabel = "Messwert anzeigen") {
                        index = i
                        tapped = true
                    },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(Modifier.height(95.dp).fillMaxWidth()) {
                        val bottom = size.height - 10.dp.toPx()
                        val x = size.width / 2
                        val y = bottom - (bottom - 10.dp.toPx()) * ((p.y - floor) / range).toFloat()
                        drawLine(
                            muted.copy(alpha = .3f),
                            Offset(0f, bottom),
                            Offset(size.width, bottom),
                        )
                        fun yAt(j: Int) =
                            bottom -
                                (bottom - 10.dp.toPx()) * ((points[j].y - floor) / range).toFloat()
                        if (i > 0)
                            drawLine(
                                accent,
                                Offset(0f, (y + yAt(i - 1)) / 2),
                                Offset(x, y),
                                2.dp.toPx(),
                            )
                        if (i < points.lastIndex)
                            drawLine(
                                accent,
                                Offset(x, y),
                                Offset(size.width, (y + yAt(i + 1)) / 2),
                                2.dp.toPx(),
                            )
                        drawCircle(accent, (if (index == i) 5 else 3).dp.toPx(), Offset(x, y))
                    }
                    Text(p.label, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
        }
        if (!compact || tapped) Hint(point.info)
        var table by remember { mutableStateOf(false) }
        TextButton({ table = !table }) {
            Text(if (table) "Tabelle schließen" else "Werte als Tabelle")
        }
        if (table)
            points.forEach { Text(it.label + " · " + it.y.fmt() + " " + unit + " · " + it.info) }
    }
}

@Composable
fun ExerciseChoice(data: Snapshot, ids: List<String>, current: String?, change: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Action(current?.let { data.exercise(it).label }?.plus(" ▾") ?: "Alle Übungen ▾") {
            open = true
        }
        DropdownMenu(open, { open = false }) {
            ids.forEach { id ->
                DropdownMenuItem(
                    { Text(if (id == "") "Alle Übungen" else data.exercise(id).label) },
                    {
                        change(id)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
fun Progress(stats: Analysis, vm: GymViewModel, go: (Int) -> Unit) {
    val d = stats.data
    var panel by remember { mutableStateOf("") }
    var period by remember { mutableStateOf("30 T") }
    val id =
        d.phase?.focus?.takeIf { focus -> stats.efforts.any { it.exercise == focus } }
            ?: stats.efforts.lastOrNull()?.exercise
    val weight = d.phase?.mode == LOSE && d.profile?.showWeight == true && d.weights.isNotEmpty()
    if (stats.history.isNotEmpty()) WeeklyReportSummary(stats)
    if (id == null && !weight) {
        Heading("Hier beginnt dein Trend.", 25)
        Hint(
            "Schließe ein Training mit Arbeitssätzen ab. Mit vergleichbaren Einheiten wird deine Entwicklung sichtbar."
        )
        Primary(if (d.live == null) "Training starten" else "Training fortsetzen") { go(1) }
    } else {
        Hint(if (weight) "Gewichtstrend" else "Kraftentwicklung")
        WrappedChoices(listOf("7 T", "30 T", "90 T", "365 T", "Alle"), period) { period = it }
        val from = stats.today.minusDays((period.substringBefore(" ").toLongOrNull() ?: 100000) - 1)
        if (weight)
            Chart(
                "Körpergewicht",
                "kg",
                d.weights
                    .sortedBy { it.day }
                    .filter { it.day >= from.toEpochDay() }
                    .map { Point(it.day.calendar().short(), it.grams / 1000.0, "Gemessen") },
                compact = true,
            )
        else if (id != null)
            Chart(
                d.exercise(id).label + " · Max. Last",
                "kg",
                stats.efforts
                    .filter { it.exercise == id && it.day >= from }
                    .map {
                        Point(it.day.short(), it.max, it.work.joinToString { s -> s.performance })
                    },
                compact = true,
            )

    }
    Column {
        if (id != null)
            Route("Übungsentwicklung", "Last, Schätzwerte und Rekorde") {
                panel = "Übungsentwicklung"
            }
        if (id != null || d.activeDays.isNotEmpty())
            Route("Muskelgruppen", "Diese Woche · bestätigt und geplant") {
                panel = "Muskelgruppen"
            }
        CardioHistoryEntry(stats, vm)
        Route("Verlauf", "Alle abgeschlossenen Krafteinheiten") { go(3) }
        if (d.profile?.showWeight == true)
            Route("Gewicht erfassen") { vm.destination.value = "gymos.weight" }
    }
    when (panel) {
        "Muskelgruppen" -> MuscleMap(stats) { panel = "" }
        "Übungsentwicklung" -> Sheet(panel, { panel = "" }) { Analytics(stats, vm, go) }
    }
}

@Composable
fun Analytics(stats: Analysis, vm: GymViewModel, go: (Int) -> Unit) {

    val ids = stats.efforts.asReversed().map { it.exercise }.distinct()
    var goals by remember { mutableStateOf(false) }
    var weight by remember { mutableStateOf(false) }
    if (goals) Goals(stats.data, vm) { goals = false }
    if (weight) Weigh(stats.data, vm) { weight = false }
    val phase = stats.data.phase
    val showWeight = stats.data.profile?.showWeight == true
    if (phase != null)
        Route(phase.mode, phase.focus?.let { stats.data.exercise(it).label }) { goals = true }
    if (showWeight && phase?.mode == LOSE && stats.data.weights.isNotEmpty()) {
        WeightSummary(stats.data, stats.today)
        BodyTrend(stats.data, stats.today)
    }
    if (ids.isEmpty()) {
        Heading("Woran misst du Fortschritt?")
        Action(
            stats.data.phase?.focus?.let { stats.data.exercise(it).label } ?: "Fokusübung wählen"
        ) {
            goals = true
        }
        if (stats.data.profile?.showWeight == true) Action("Gewicht eintragen") { weight = true }
        Primary("Erstes Training auswählen") { go(1) }
        Hint("Schließe ein Training mit Arbeitssätzen ab, um deine Entwicklung zu sehen.")
        return
    }
    val focus = stats.data.phase?.focus ?: ids.first()
    if (showWeight)
        Route(
            "Gewichtsverlauf",
            stats.data.weights.maxByOrNull { it.day }?.let { it.grams.kgText() + " kg" },
        ) {
            weight = true
        }
    phase?.focus?.let { id ->
        if (phase.goalKg != null) {
            val latest =
                stats.efforts.lastOrNull { it.exercise == id && it.day.toEpochDay() >= phase.since }
            Label("Etappenziel")
            Heading(phase.goalKg.fmt() + " kg · " + phase.count + " × " + phase.reps, 26)
            if (latest != null) {
                val gaps = phase.gaps(latest.work)
                Track(1f - gaps.sum().toFloat() / (phase.count * phase.reps))
                Hint(
                    if (gaps.sum() == 0) "Ziel erreicht"
                    else "Offene Wiederholungen je Satz · " + gaps.joinToString(" / ")
                )
            }
        }
    }
    ForceTrend(stats, focus)
    ReportLink(stats, vm)
    val previous =
        stats.efforts
            .filter { it.day >= stats.week.minusWeeks(1) && it.day <= stats.today.minusWeeks(1) }
            .sumOf { it.volume }
    val total = stats.volume(stats.week)
    val start =
        listOfNotNull(
                stats.data.profile?.firstDay?.calendar(),
                stats.history.lastOrNull()?.start?.date(stats.zone),
            )
            .minOrNull() ?: stats.today
    val known = (1L..4L).filter { stats.week.minusWeeks(it) >= start }
    val weeks = known.count { stats.weekCount(stats.week.minusWeeks(it)) > 0 }
    if (total > 0)
        Hint(
            "Woche · " +
                total.fmt() +
                " kg" +
                if (previous > 0 && stats.week.minusWeeks(1) >= start)
                    " · " +
                        ((total / previous - 1) * 100).fmt() +
                        " % zum gleichen Zeitraum der Vorwoche"
                else ""
        )
    if (known.isNotEmpty()) Hint("Konstanz · $weeks von ${known.size} abgeschlossenen Wochen aktiv")
    HorizontalDivider(color = Line)
    Heading("Leistungsanalyse", 26)
    val periods = listOf("7 Tage", "30 Tage", "90 Tage", "365 Tage", "Gesamt")
    var period by remember { mutableStateOf(periods[1]) }
    WrappedChoices(periods, period) { period = it }
    val from = stats.today.minusDays((period.substringBefore(" ").toLongOrNull() ?: 100000) - 1)
    val data = stats.data
    var choice by remember { mutableStateOf(data.phase?.focus ?: ids.first()) }
    val selected = choice.takeIf { it in ids } ?: ids.first()
    ExerciseChoice(data, ids, selected) { choice = it }
    val efforts = stats.efforts.filter { it.day >= from }
    val series = efforts.filter { it.exercise == selected }
    fun points(metric: (Effort) -> Double?) =
        series.mapNotNull { e ->
            metric(e)?.let {
                Point(
                    e.day.short(),
                    it,
                    e.session.name + " · " + e.work.joinToString { s -> s.performance },
                )
            }
        }
    val views = listOf("Last", "1RM", "Volumen", "Wdh.", "Rekorde")
    var view by remember { mutableStateOf(views.first()) }
    WrappedChoices(views, view) { view = it }
    if (view == "Last") Chart("Maximalgewicht", "kg", points { it.max })
    if (view == "1RM") Chart("1RM · Schätzung bis 12 Wdh.", "kg", points { it.e1 })
    if (view == "Volumen") Chart("Übungsvolumen", "kg", points { it.volume })
    val weights = series.flatMap { it.work }.map { it.kg }.distinct().sortedDescending()
    if (view == "Wdh." && weights.isEmpty()) Hint("Für diesen Zeitraum fehlen Arbeitssätze.")
    if (view == "Wdh." && weights.isNotEmpty()) {
        var kg by remember(weights) { mutableDoubleStateOf(weights.first()) }
        Choices(weights.map { it.fmt() + " kg" }, kg.fmt() + " kg") { label ->
            kg = weights.first { it.fmt() + " kg" == label }
        }
        Chart(
            "Wiederholungen bei ${kg.fmt()} kg",
            "Wdh.",
            points { e -> e.work.filter { it.kg == kg }.maxOfOrNull { it.reps.toDouble() } },
        )
    }
    val records = stats.records.filter { it.effort.exercise == selected && it.effort.day >= from }
    if (view == "Rekorde")
        Chart(
            "Persönliche Rekorde",
            "Rekorde",
            records
                .groupBy { it.effort.day }
                .toSortedMap()
                .map { (date, list) ->
                    Point(
                        date.short(),
                        list.size.toDouble(),
                        list.joinToString { it.title + " " + it.value },
                    )
                },
        )
    Heading("Alle Übungen", 26)
    val metrics = listOf("Volumen", "Häufigkeit", "Dauer", "Muskelgruppen")
    var metric by remember { mutableStateOf(metrics.first()) }
    WrappedChoices(metrics, metric) { metric = it }
    val sessions =
        stats.history
            .filter { it.start.date(stats.zone) >= from }
            .groupBy { it.start.date(stats.zone).monday() }
            .toSortedMap()
    fun weeks(metric: (List<WorkoutSession>) -> Double) =
        sessions.map { (day, rows) ->
            Point(
                day.short(),
                metric(rows),
                "Woche ab " +
                    day.short() +
                    " · " +
                    rows.joinToString { it.name + " " + it.start.date(stats.zone).short() },
            )
        }
    if (metric == "Volumen")
        Chart(
            "Volumen pro Woche",
            "kg",
            weeks { list -> efforts.filter { it.session in list }.sumOf { it.volume } },
        )
    if (metric == "Häufigkeit")
        Chart("Trainingsfrequenz", "Einheiten", weeks { it.size.toDouble() })
    if (metric == "Dauer")
        Chart(
            "Ø Dauer pro Woche",
            "min",
            weeks { list -> list.map { (it.end!! - it.start) / 60000.0 }.average() },
        )
    if (metric == "Muskelgruppen")
        Chart(
            "Arbeitssätze je Muskelgruppe",
            "Sätze",
            efforts
                .groupBy { data.exercise(it.exercise).muscle }
                .map { (group, rows) ->
                    Point(
                        group,
                        rows.sumOf { it.work.size }.toDouble(),
                        rows.map { data.exercise(it.exercise).name }.distinct().joinToString(),
                    )
                },
        )
}

@Composable
fun History(stats: Analysis, vm: GymViewModel, go: (Int) -> Unit, open: (String) -> Unit) {
    val data = stats.data
    var filter by rememberSaveable { mutableStateOf("") }
    var calendar by rememberSaveable { mutableStateOf(false) }
    var month by rememberSaveable { mutableStateOf(YearMonth.from(stats.today)) }
    var date by rememberSaveable { mutableStateOf<LocalDate?>(null) }
    val sessions = remember(stats, filter) {
        stats.history.filter { session ->
            filter.isEmpty() || data.movesOf(session.id).any { it.exercise == filter && !it.skipped }
        }
    }
    val sessionDays = remember(sessions, stats.zone) { sessions.map { it.start.date(stats.zone) }.toSet() }

    CardioHistoryEntry(stats, vm)
    if (data.history.isEmpty()) {
        WeekStrip(stats)
        Heading(if (data.cardio.isEmpty()) "Hier beginnt dein Verlauf." else "Hier beginnt dein Kraftverlauf.")
        Hint("Nach dem Abschluss findest du hier Gewichte, Sätze und Notizen.")
        Primary(if (data.live == null) "Training starten" else "Training fortsetzen") {
            if (data.live != null) go(1)
            else
                vm.runAction({ go(1) }) {
                    start(stats.next?.takeIf { it.first == stats.today }?.second)
                }
        }
        Action("Plan auswählen") { go(1) }
        return
    }
    WeeklyReportSummary(stats)
    ReportLink(stats, vm)
    WrappedChoices(listOf("Liste", "Kalender"), if (calendar) "Kalender" else "Liste") {
        calendar = it == "Kalender"
        date = null
    }
    ExerciseChoice(data, listOf("") + stats.efforts.map { it.exercise }.distinct(), filter.takeIf { it.isNotEmpty() }) { filter = it }
    if (calendar)
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton({
                    month = month.minusMonths(1)
                    date = null
                }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Zurück")
                }
                Text(
                    month.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.GERMAN)),
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                IconButton({
                    month = month.plusMonths(1)
                    date = null
                }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Weiter")
                }
            }
            Hint("Kalender · bei Bedarf horizontal wischen. Markierte Tage enthalten Trainings.")
            Column(Modifier.horizontalScroll(rememberScrollState()).width(336.dp)) {
                Row {
                    weekdays.forEach { Text(it, Modifier.weight(1f), textAlign = TextAlign.Center) }
                }
                val first = month.atDay(1).monday()
                repeat(6) { week ->
                    Row {
                        repeat(7) { i ->
                            val day = first.plusDays(week * 7L + i)
                            val done = day in sessionDays
                            Box(
                                Modifier.width(48.dp)
                                    .heightIn(min = 48.dp)
                                    .background(
                                        if (date == day) Accent.copy(alpha = .18f)
                                        else MaterialTheme.colorScheme.surface,
                                        rounded,
                                    )
                                    .semantics {
                                        contentDescription = day.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)) +
                                            if (done) ", Training vorhanden" else ", kein Training"
                                        selected = date == day
                                    }
                                    .clickable(enabled = YearMonth.from(day) == month, role = Role.Button, onClickLabel = "Tag auswählen") {
                                        date = if (date == day) null else day
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (YearMonth.from(day) == month)
                                    Text(
                                        day.dayOfMonth.toString() + if (done) "•" else "",
                                        color = if (done) Accent else Muted,
                                    )
                            }
                        }
                    }
                }
            }
        }
    val shown = remember(sessions, calendar, date, month, stats.zone) {
        sessions.filter {
            !calendar || if (date == null) YearMonth.from(it.start.date(stats.zone)) == month
            else it.start.date(stats.zone) == date
        }
    }
    if (shown.isEmpty()) {
        Hint("Keine Trainings gefunden.")
        Action("Filter zurücksetzen") {
            filter = ""
            date = null
            calendar = false
        }
    }
    var pageIndex by rememberSaveable(date, month, filter, calendar) { mutableIntStateOf(0) }
    val pageSize = 20
    val lastPage = (shown.size - 1).coerceAtLeast(0) / pageSize
    val page = pageIndex.coerceIn(0, lastPage)
    val pageStart = page * pageSize
    if (shown.size > pageSize) Hint("Trainings ${pageStart + 1}–${minOf(pageStart + pageSize, shown.size)} von ${shown.size}")
    if (page > 0) TextButton({ pageIndex = page - 1 }) { Text("Neuere Trainings") }
    // Render a bounded page, never a cumulatively growing list of all past sessions.
    shown.subList(pageStart, minOf(pageStart + pageSize, shown.size)).groupBy { it.start.date(stats.zone) }.forEach { (day, rows) ->
        Heading(day.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM yyyy", Locale.GERMAN)), 18)
        rows.forEach { session ->
            val work = stats.effortRows(session)
            val sets = work.sumOf { it.work.size }
            val volume = work.sumOf { it.volume }
            val seconds = ((session.end!! - session.start) / 1000).coerceAtLeast(0)
            val duration = if (seconds < 60) "$seconds Sek." else "${seconds / 60} Min." + if (seconds % 60 > 0) " ${seconds % 60} Sek." else ""
            Row(Modifier.fillMaxWidth().clickable(role=Role.Button, onClickLabel="Trainingsdetails öffnen") { open(session.id) }
                .heightIn(min=72.dp).padding(vertical=10.dp), verticalAlignment=Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    Heading(session.name, 18)
                    if (volume > 0) Text(volume.fmt() + " kg · Volumen", fontSize=20.sp, color=Accent, fontWeight=FontWeight.Bold)
                    else Hint("Keine bestätigten Arbeitssätze")
                    Hint("$sets ${if (sets==1) "Arbeitssatz" else "Arbeitssätze"} · $duration")
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint=Accent)
            }
            HorizontalDivider(color=Line)
        }
    }
    if (page < lastPage) Action("Ältere Trainings") { pageIndex = page + 1 }
}

/** A compact, unfiltered weekly snapshot; all calculations use the existing Analysis rules. */
@Composable
private fun WeeklyReportSummary(stats: Analysis) {
    val completed = stats.weekCount(stats.week)
    val volume = stats.volume(stats.week)
    val sets = stats.efforts.filter { it.day.monday() == stats.week }.sumOf { it.work.size }
    Panel {
        Label("DIESE WOCHE")
        Hint(stats.week.short() + " – " + stats.week.plusDays(6).short())
        Text(volume.fmt() + " kg", fontSize = 32.sp, lineHeight = 37.sp, color = Accent, fontWeight = FontWeight.Black)
        Hint("Bestätigtes Trainingsvolumen")
        HorizontalDivider(color = Line)
        Text("$completed abgeschlossene Trainings", fontWeight = FontWeight.Bold)
        Hint("$sets Arbeitssätze")
    }
}
