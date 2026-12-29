package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Mix uses the persona already selected for the current reading; it does not roll again. */
internal fun visualCoachPersona(preferred: String, token: String): String =
    when (preferred) {
        "Beast", "Strategist", "Mentor" -> preferred
        "Mix" -> listOf("Beast", "Strategist", "Mentor").getOrNull(
            token.substringAfterLast(':').substringBefore('.').toIntOrNull() ?: -1
        ) ?: "Mentor"
        else -> "Mentor"
    }

@Composable
fun CoachFace(
    title: String,
    message: String,
    metric: String? = null,
    button: String? = null,
    persona: String = "Mentor",
    click: () -> Unit = {},
) {
    val beast = persona == "Beast"
    val strategist = persona == "Strategist"
    // One deliberately light mission card in the graphite interface. The Beast accent is
    // restrained dark rust on lime (readable even in the light theme), not a new theme.
    val heroAccent = if (beast) Color(0xFF842C12) else OnLimeSoft
    val titleFont = if (beast) "sans-serif-condensed" else "sans-serif"
    val titleSize = if (beast) 34 else if (strategist) 30 else 28
    Surface(Modifier.fillMaxWidth(), color = Lime, contentColor = OnLime, shape = coachShape) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(grid)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(36.dp).background(Ink, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.mark),
                        null,
                        tint = Lime,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.width(grid))
                Column(Modifier.weight(1f)) {
                    Text(
                        "DEIN COACH",
                        color = OnLimeSoft,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        letterSpacing = 1.2.sp,
                    )
                    Text(
                        when (persona) {
                            "Beast" -> "BEAST  /  FOKUS"
                            "Strategist" -> "STRATEGIST  /  PLAN"
                            else -> "MENTOR  /  BALANCE"
                        },
                        color = heroAccent,
                        fontWeight = FontWeight.Black,
                        fontSize = 12.sp,
                        letterSpacing = .7.sp,
                    )
                }
            }
            if (beast) {
                // A short editorial rule adds intensity without a competing bright card.
                Box(Modifier.width(42.dp).height(3.dp).background(heroAccent, CircleShape))
            }
            if (strategist && metric != null) {
                Text(
                    metric,
                    color = OnLime,
                    fontWeight = FontWeight.Black,
                    fontSize = 30.sp,
                    lineHeight = 34.sp,
                    modifier = Modifier.semantics { heading() },
                )
            }
            Text(
                if (beast) title.uppercase(Locale.GERMAN) else title,
                fontFamily = androidx.compose.ui.text.font.FontFamily(
                    androidx.compose.ui.text.font.Typeface(
                        android.graphics.Typeface.create(titleFont, android.graphics.Typeface.BOLD)
                    )
                ),
                color = OnLime,
                fontWeight = if (beast || strategist) FontWeight.Black else FontWeight.Bold,
                fontSize = titleSize.sp,
                lineHeight = (titleSize + 4).sp,
                letterSpacing = if (beast) (-.7).sp else (-.3).sp,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                message,
                color = OnLimeSoft,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = if (beast) FontWeight.Medium else FontWeight.Normal,
            )
            if (!strategist && metric != null)
                Text(
                    metric,
                    color = OnLime,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                )
            if (button != null)
                Button(
                    click,
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = rounded,
                    colors = ButtonDefaults.buttonColors(containerColor = Ink, contentColor = Lime),
                ) { Text(button, fontWeight = FontWeight.Bold) }
        }
    }
}

internal fun weekDayStatus(done: Boolean, planned: Boolean, today: Boolean): String = buildList {
    if (today) add("Heute")
    if (done) add("Abgeschlossen")
    if (planned) add("Geplant")
    if (!done && !planned) add("Kein Training geplant")
}.joinToString(", ")

@Composable
fun WeekStrip(stats: Analysis) {
    val data = stats.data
    val goal = data.weeklyOn(stats.today)
    val ratio by
        androidx.compose.animation.core.animateFloatAsState(
            (stats.count.toFloat() / goal).coerceIn(0f, 1f),
            animationSpec =
                if (LocalMotion.current) androidx.compose.animation.core.spring()
                else androidx.compose.animation.core.snap(),
            label = "Wochenziel",
        )
    val accent = Accent
    val fontScale = LocalDensity.current.fontScale
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val availableWidth = maxWidth
        // Never fit seven tiny, clipped day cells into a narrow panel at high font scale.
        val columns = when {
            fontScale >= 1.8f && availableWidth < 320.dp -> 3
            fontScale > 1.25f || availableWidth < 280.dp -> 4
            else -> 7
        }
        val circle = if (fontScale > 1.25f) 42.dp else 32.dp
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (fontScale > 1.25f || availableWidth < 260.dp) {
                Label("Diese Woche")
                Hint("${stats.count} / $goal Einheiten")
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { Label("Diese Woche") }
                    Hint("${stats.count} / $goal Einheiten")
                }
            }
            weekdays.indices.chunked(columns).forEach { dayIndices ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    dayIndices.forEach { i ->
                        val date = stats.week.plusDays(i.toLong())
                        val done = stats.history.any { it.start.date(stats.zone) == date }
                        val planned = data.schedule.any {
                            it.weekday == i + 1 &&
                                date.toEpochDay() >= it.since &&
                                date.toEpochDay() < (it.until ?: Long.MAX_VALUE)
                        }
                        val today = stats.today == date
                        val spokenDate = date.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN))
                        Column(
                            Modifier.weight(1f).clearAndSetSemantics {
                                contentDescription = spokenDate
                                stateDescription = weekDayStatus(done, planned, today)
                            },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                weekdays[i],
                                fontSize = 12.sp,
                                color = if (today) Accent else Muted,
                                fontWeight = if (today) FontWeight.ExtraBold else FontWeight.Bold,
                            )
                            Box(
                                Modifier.size(circle)
                                    .background(if (done) Lime else Raised, CircleShape)
                                    .border(if (today) 2.dp else 0.dp,
                                        if (today) accent else Color.Transparent, CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (done)
                                    Icon(androidx.compose.material.icons.Icons.Default.Check,
                                        null, tint = OnLime)
                                else Text(date.dayOfMonth.toString(), fontSize = 12.sp)
                            }
                            Spacer(Modifier.height(6.dp))
                            Canvas(Modifier.size(6.dp)) { if (planned) drawCircle(accent) }
                        }
                    }
                    repeat(columns - dayIndices.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            Hint("✓ Abgeschlossen · • Geplant · Ring: heute")
            Track(ratio)
        }
    }
}

@Composable
fun Overview(stats: Analysis, vm: GymViewModel, go: (Int) -> Unit, open: (String) -> Unit) {
    val data = stats.data
    val live = data.live
    val done = stats.history.firstOrNull { it.start.date(stats.zone) == stats.today }
    val next = stats.next
    val rest = live == null && done == null && next != null && next.first > stats.today
    var showImpulse by remember { mutableStateOf(false) }
    val empty = live == null && done == null && next == null && stats.history.isEmpty()
    val reading = keepReading(stats, vm)
    val note = stats.voice(reading)
    Column {
        Title("Heute")
        Hint(stats.today.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)))
    }
    if (empty) {
        Heading("Dein erster Schritt.", 25)
        Hint(
            "Erstelle einen Plan oder starte direkt frei. GYM.OS lernt mit deinen bestätigten Sätzen."
        )
    }
    if (rest) {
        Label("Geplanter Ruhetag")
        Heading("Erholung zählt.", 32)
        Hint("Dein nächstes Training steht am " + next!!.first.short() + " an.")
    }
    if (!rest)
        Surface(Modifier.fillMaxWidth(), shape = rounded) {
            Column {
                if (!rest && live == null) {
                    Box {
                        Image(
                            painterResource(R.drawable.training),
                            null,
                            Modifier.fillMaxWidth().height(if (empty) 164.dp else 104.dp),
                            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                        )
                        Box(Modifier.align(Alignment.TopEnd).padding(8.dp)) {
                            MusicButton(data, vm)
                        }
                    }
                }
                if (!empty)
                    Column(Modifier.padding(16.dp)) {
                        Label(
                            when {
                                live != null -> "Training läuft"
                                done != null -> "Abgeschlossen"
                                rest -> "Nächster Termin · " + next!!.first.short()
                                else -> "Nächste Einheit"
                            }
                        )
                        Heading(
                            live?.name ?: done?.name ?: next?.second?.name ?: "Freies Training",
                            25,
                        )
                        if (live != null)
                            Hint(
                                "${data.movesOf(live.id).sumOf{data.setsOf(it.id).count{r->r.confirmed}}} bestätigte Sätze"
                            )
                        else if (done != null) Hint("Einheit gespeichert")
                        else
                            next?.second?.let { day ->
                                val items = data.targetsOf(day.id)
                                Hint(
                                    "${items.size} Übungen  /  ca. ${items.sumOf{it.goal.minutes()}} min"
                                )
                            }
                    }
            }
        }
    if (!rest)
        Primary(
            when {
                live != null -> "Training fortsetzen"
                done != null -> "Ergebnis ansehen"
                rest -> "Training ansehen"
                empty -> "Trainingsplan wählen"
                else -> "Training starten"
            }
        ) {
            when {
                live != null || rest || empty -> go(1)
                done != null -> open(done.id)
                else -> vm.runAction({ go(1) }) { start(next?.second) }
            }
        }
    if (!empty) {
        Panel(Modifier.clickable { vm.destination.value = "gymos.calendar" }) { WeekStrip(stats) }
    }
    val showConcreteCoach = reading.category in listOf(1, 8, 16) && stats.plannedTip() != null
    if (showConcreteCoach || data.options.quotes) {
        Surface(
            Modifier.fillMaxWidth().clickable {
                if (data.options.quotes) showImpulse = true else go(2)
            },
            shape = rounded,
            color = Raised,
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                Label("✦  Dein Coach")
                Heading(note.title, 18)
                Text(note.brief, fontSize = 16.sp, lineHeight = 22.sp)
                if (showConcreteCoach && data.options.quotes && note.brief != reading.short)
                    Hint(reading.short)
            }
        }
        if (showImpulse)
            Sheet("Persönlicher Impuls", { showImpulse = false }) {
                Title(note.title)
                if (showConcreteCoach) Text(note.brief, fontSize = 18.sp)
                Text(reading.long, fontSize = 18.sp, lineHeight = 28.sp)
            }
    }
    if (empty) {
        TextButton({ vm.runAction({ go(1) }) { start() } }, Modifier.fillMaxWidth()) {
            Text("Freies Training starten")
        }
        return
    }
    if (rest)
        Route("Woche ansehen", "Nächste Einheit · " + next!!.second.name) {
            vm.destination.value = "gymos.calendar"
        }
    if (!rest && data.profile?.showWeight == true)
        Route(
            "Gewicht" +
                (data.weights.maxByOrNull { it.day }?.let { "  " + it.grams.kgText() + " kg" }
                    ?: " eintragen")
        ) {
            vm.destination.value = "gymos.weight"
        }
    HealthToday(stats.today)
}

@Composable
fun Coach(stats: Analysis, vm: GymViewModel, go: (Int) -> Unit) {
    val data = stats.data
    val phase = data.phase
    val ids =
        (listOfNotNull(phase?.focus) + stats.efforts.asReversed().map { it.exercise }).distinct()
    var selected by remember(phase?.id) { mutableStateOf<String?>(null) }
    val planned = remember(stats) { stats.plannedTip() }
    val exercise = selected?.takeIf { it in ids } ?: planned?.exercise ?: ids.firstOrNull()
    val tip =
        remember(stats, exercise) {
            planned?.takeIf { it.exercise == exercise } ?: stats.focusTip(exercise)
        }
    val saved =
        if (tip != null && tip === planned)
            stats.next?.let { stats.pending(it.second.id, tip.exercise, tip.last.goal) }
        else null
    var goals by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf(false) }
    Column {
        Title("Coach")
        Label("Nächste Mission")
    }
    var panel by remember { mutableStateOf("") }
    val reading = keepReading(stats, vm)
    val note = stats.voice(reading)
    val heroPersona = visualCoachPersona(data.options.persona, reading.token)
    if (data.live != null)
        CoachFace(
            "Deine Einheit läuft.",
            if (data.options.quotes) note.brief else "Deine Sätze sind gespeichert.",
            button = "Weitertrainieren",
            persona = heroPersona,
        ) {
            go(1)
        }
    else if (tip != null && tip.evidence.isNotEmpty()) {
        val name = data.exercise(tip.exercise).name
        CoachFace(
            if (saved != null) "Deine Vormerkung."
            else
                when (tip.reason) {
                    Advice.ONE -> "Eine\nWiederholung."
                    Advice.RAISE -> "Nächste Stufe."
                    else -> name
                },
            name +
                " · " +
                stringResource(tip.reason.message) +
                "\nZuletzt " +
                tip.last.sets.joinToString(" / ") { it.reps.toString() } +
                " Wdh.",
            (saved?.load ?: tip.kg)?.let {
                it.fmt() + " kg  /  " + (saved?.rows() ?: tip.reps).joinToString(" / ")
            },
            "Empfehlung ansehen",
            persona = heroPersona,
        ) {
            panel = "Empfehlung"
        }
    } else
        CoachFace(
            if (data.phases.any { it.status == PAUSED }) "Ziel pausiert." else "Dein Anfang zählt.",
            "Nach zwei vergleichbaren Einheiten prüfe ich deine Last.",
            button = if (data.activeDays.isEmpty()) "Training planen" else "Training ansehen",
            persona = heroPersona,
        ) {
            go(1)
        }
    Hint(
        "${stats.count} / ${data.weeklyOn(stats.today)} Einheiten · ${stats.volume(stats.week).fmt()} kg diese Woche"
    )
    Route(
        "Frag deinen Coach",
        if (data.options.memory && data.options.topic.isNotBlank())
            "Zuletzt · " + data.options.topic
        else "Deine Fragen · lokal beantwortet",
    ) {
        panel = "Fragen"
    }
    Column {
        Label("Deine Vision")
        Heading(
            data.options.vision.ifBlank {
                if (data.options.fitness) "Kraft & Fitness"
                else phase?.mode ?: "Dein persönliches Ziel"
            },
            24,
        )
        if (data.options.quotes)
            TextButton({ panel = "Persönlicher Impuls" }) { Text("Persönlichen Impuls öffnen  ›") }
    }
    Column {
        ReportLink(stats, vm)
        Route("Zielpfad", phase?.focus?.let { data.exercise(it).label } ?: "Persönliche Vision") {
            panel = "Zielpfad"
        }
        if (data.live == null && stats.history.isNotEmpty()) NextWeek(stats, vm)
        Route("Monatsbilanz") { panel = "Monat" }
        Route(
            "Plan anpassen",
            if (data.planUndo.isEmpty()) "Zeitbudget prüfen" else "Rücknahme prüfen",
        ) {
            panel = "Plan"
        }
        Route("Coach-Gedächtnis", data.options.persona) { panel = "Gedächtnis" }
        Route("Konstanz & Ausblick") { panel = "Entwicklung" }
    }
    when (panel) {
        "Fragen" -> Ask(stats, vm, go) { panel = "" }
        "Monat" -> MonthReview(stats) { panel = "" }
        "Plan" -> PlanReview(data, vm) { panel = "" }
        "Gedächtnis" -> Memory(stats, vm) { panel = "" }
        "Persönlicher Impuls" ->
            Sheet(panel, { panel = "" }) {
                Image(
                    painterResource(R.drawable.training),
                    null,
                    Modifier.fillMaxWidth().aspectRatio(2.5f).clip(rounded),
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                )
                if (data.options.vision.isNotBlank()) {
                    Label("Deine Vision")
                    Heading(data.options.vision, 26)
                }
                Title(note.title)
                Text(note.brief)
                if (note.brief != reading.short) Text(reading.short)
                Text(reading.long, fontSize = 18.sp, lineHeight = 28.sp)
                if (data.options.memory) {
                    val k = reading.preferenceKey()
                    Choices(
                        listOf("Mehr davon", "Nicht mein Stil"),
                        when (data.options.taste[k]) {
                            1 -> "Mehr davon"
                            -1 -> "Nicht mein Stil"
                            else -> ""
                        },
                    ) { v ->
                        vm.runAction {
                            changeOptions {
                                it.copy(taste = it.taste + (k to if (v == "Mehr davon") 1 else -1))
                            }
                        }
                    }
                }
            }
        "Empfehlung" -> if (tip != null) Sheet(panel, { panel = "" }) { TipBody(stats, tip, vm) }
        "Zielpfad" -> Roadmap(stats, vm) { panel = "" }
        "Entwicklung" ->
            Sheet(panel, { panel = "" }) {
                if (ids.size > 1) ExerciseChoice(data, ids, exercise) { selected = it }
                if (tip != null) Buddy { TipBody(stats, tip, vm) }
                stats.history
                    .firstOrNull { s -> data.decisions.any { it.resultSession == s.id } }
                    ?.let {
                        Label("Letzter Folgetest · " + it.start.date(stats.zone).short())
                        TrialResults(stats, it)
                    }
                Heading("Deine Woche", 26)
                val first = stats.history.lastOrNull()?.start?.date(stats.zone)
                if (first != null) {
                    val weeks = (1L..4L).map { stats.week.minusWeeks(it) }.filter { it >= first }
                    if (weeks.isNotEmpty()) {
                        val active = weeks.count { stats.weekCount(it) > 0 }
                        Hint("Konstanz · $active von ${weeks.size} vollen Wochen aktiv")
                        if (active < weeks.size && data.activeDays.isEmpty())
                            Text("Ein fester Termin kann dir helfen, regelmäßig zu trainieren.")
                    }
                }
                WeekStrip(stats)
                val days = data.profile?.availableDays().orEmpty()
                if (
                    days.isNotEmpty() &&
                        (days.size < data.weeklyOn(stats.today) ||
                            data.activeDays.any { it.weekday !in days })
                )
                    Route("Verfügbarkeit prüfen", stringResource(R.string.conflict)) {
                        goals = true
                    }
                Momentum(stats, vm)
                ReportLink(stats, vm)
                if (data.activeDays.isNotEmpty())
                    Route("Zeitplanung öffnen", "Termine, Dauer und Kurzversionen") { time = true }
                else Route("Training planen", "Lege deine ersten Termine fest.") { go(1) }
                val focus = exercise
                if (
                    focus != null || (data.profile?.showWeight == true && data.weights.isNotEmpty())
                )
                    Heading("Entwicklung & Ausblick", 26)
                if (focus != null) {
                    if (phase?.focus == focus && phase?.goalKg != null)
                        Hint(
                            "Etappenziel · " +
                                phase.count +
                                " × " +
                                phase.reps +
                                " bei " +
                                phase.goalKg.fmt() +
                                " kg"
                        )
                    ForceTrend(stats, focus)
                }
                if (data.profile?.showWeight == true && data.weights.isNotEmpty()) {
                    phase?.targetGrams?.let { Hint("Zielgewicht · " + it.kgText() + " kg") }
                    WeightSummary(data, stats.today)
                    BodyTrend(data, stats.today)
                }
            }
    }
    if (goals) Goals(data, vm) { goals = false }
    if (time) TimePreview(stats, vm) { time = false }
}
