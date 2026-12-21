package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun CoachFace(
    title: String,
    message: String,
    metric: String? = null,
    button: String? = null,
    click: () -> Unit = {},
) {
    Surface(Modifier.fillMaxWidth(), color = Lime, contentColor = OnLime, shape = coachShape) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(32.dp).background(OnLime, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painterResource(R.drawable.mark),
                        null,
                        tint = Lime,
                        modifier = Modifier.size(26.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Text(
                    "DEIN COACH",
                    color = OnLimeSoft,
                    fontWeight = FontWeight.Black,
                    fontSize = 12.sp,
                    letterSpacing = 1.6.sp,
                )
            }
            Text(
                title,
                color = OnLime,
                fontWeight = FontWeight.Black,
                fontSize = 27.sp,
                lineHeight = 30.sp,
                letterSpacing = (-.7).sp,
            )
            Text(
                message,
                color = OnLimeSoft,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Medium,
            )
            if (metric != null)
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
                    Modifier.heightIn(min = 48.dp),
                    colors =
                        ButtonDefaults.buttonColors(containerColor = OnLime, contentColor = Lime),
                ) {
                    Text(button, fontWeight = FontWeight.Bold)
                }
        }
    }
}

@Composable
fun WeekStrip(stats: Analysis) {
    val data = stats.data
    val goal = data.weeklyOn(stats.today)
    val ratio by
        androidx.compose.animation.core.animateFloatAsState(
            (stats.count.toFloat() / goal).coerceIn(0f, 1f),
            label = "Wochenziel",
        )
    val accent = Accent
    val base = Line
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(80.dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                    val stroke = Stroke(8.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(base, style = stroke)
                    drawArc(accent, -90f, 360 * ratio, false, style = stroke)
                }
                Text(
                    (100 * stats.count / goal).toString() + " %",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Label("Wochenziel")
                Heading(stats.count.toString() + " / " + goal, 36)
                Hint("Einheiten abgeschlossen")
            }
        }
        Row(Modifier.fillMaxWidth()) {
            weekdays.forEachIndexed { i, label ->
                val date = stats.week.plusDays(i.toLong())
                val done = stats.history.any { it.start.date(stats.zone) == date }
                val planned =
                    data.schedule.any {
                        it.weekday == i + 1 &&
                            date.toEpochDay() >= it.since &&
                            date.toEpochDay() < (it.until ?: Long.MAX_VALUE)
                    }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        color = if (stats.today == date) Accent else Muted,
                        fontWeight = FontWeight.Bold,
                    )
                    Box(
                        Modifier.size(32.dp)
                            .background(if (done) Lime else Raised, CircleShape)
                            .border(
                                1.dp,
                                if (date == stats.today) Accent else Color.Transparent,
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (done)
                            Icon(
                                painterResource(R.drawable.mark),
                                "Training am " + date.short(),
                                tint = OnLime,
                            )
                        else Text(date.dayOfMonth.toString(), fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    Canvas(Modifier.size(6.dp)) { if (planned) drawCircle(accent) }
                }
            }
        }
        Hint("Punkt · geplant     /// · trainiert")
    }
}

@Composable
fun Overview(stats: Analysis, vm: GymViewModel, go: (Int) -> Unit, open: (String) -> Unit) {
    val data = stats.data
    val live = data.live
    val phase = data.phase
    val done = stats.history.firstOrNull { it.start.date(stats.zone) == stats.today }
    val next = stats.next
    val scheduled = next?.takeIf { it.first == stats.today }?.second
    val rest = next != null && scheduled == null
    var weigh by remember { mutableStateOf(false) }
    var goals by remember { mutableStateOf(false) }
    var plan by remember { mutableStateOf<PlanDraft?>(null) }
    val tip = remember(stats) { stats.focusTip() }
    val pending = tip?.let { stats.pending(it.last.session.day, it.exercise, it.last.goal) }
    val milestone =
        tip?.let {
            phase
                ?.takeIf { p -> p.focus == it.exercise }
                ?.milestone(it.last, data.exercise(it.exercise).name)
        }
    Column {
        Label(stats.today.format(DateTimeFormatter.ofPattern("EEEE, d. MMMM", Locale.GERMAN)))
        Title("Heute")
    }
    when {
        live != null ->
            CoachFace(
                "Weiter geht’s.",
                "Deine bestätigten Sätze sind gespeichert. Mach bei deiner offenen Einheit weiter.",
                live.name,
            )
        done != null && data.decisions.any { it.resultSession == done.id } -> {
            val d = data.decisions.first { it.resultSession == done.id }
            CoachFace(
                d.outcome(stats).label + ".",
                "Vergleiche deine Vorgabe mit den bestätigten Sätzen im Ergebnis.",
                data.exercise(d.exercise).name,
            )
        }
        pending != null ->
            CoachFace(
                "Dein Versuch steht.",
                data.exercise(pending.exercise).label + " · für die nächste passende Einheit.",
                pending.load.fmt() + " kg   /   " + pending.rows().joinToString(" · "),
                "Vormerkung ansehen",
            ) {
                go(2)
            }
        tip != null -> {
            val name = data.exercise(tip.exercise).name
            CoachFace(
                when {
                    milestone?.startsWith("Etappenziel erreicht") == true -> "Ziel erreicht."
                    tip.kg != null -> "Zeit für den nächsten Schritt."
                    else -> name
                },
                milestone
                    ?: ((if (tip.kg != null) "$name · " else "") +
                        stringResource(tip.reason.message)),
                tip.kg?.let { it.fmt() + " kg   /   " + tip.reps.joinToString(" · ") },
                "Empfehlung ansehen",
            ) {
                go(2)
            }
        }
        done != null ->
            CoachFace(
                "Einheit geschafft.",
                "Dein Training ist gespeichert. Im Ergebnis kannst du die Sätze noch einmal prüfen.",
            )
        rest ->
            CoachFace(
                "Heute ist Ruhetag.",
                "Dein nächster Termin ist am " +
                    next.first.short() +
                    ". Prüfe, wie er in deine Woche passt.",
                button = "Zur Zeitplanung",
            ) {
                go(2)
            }
        phase?.mode == LOSE ->
            CoachFace(
                "Kraft im Blick.",
                "Wiederhole deine Fokusübung am selben Gerät. So kannst du deine Leistung unabhängig vom Gewichtstrend verfolgen.",
                button = "Zum Coach",
            ) {
                go(2)
            }
        else ->
            CoachFace(
                if (stats.history.isEmpty()) "Dein erster Schritt." else "Bleib im Rhythmus.",
                when {
                    scheduled != null ->
                        "Heute steht " +
                            scheduled.name +
                            " an. Bestätige deine Arbeitssätze für den nächsten Vergleich."
                    phase?.focus != null ->
                        "Trainiere " +
                            data.exercise(phase.focus).label +
                            " für deinen nächsten Vergleich."
                    else -> "Starte frei oder wähle eine Vorlage, die zu deiner Woche passt."
                },
                button = if (next == null) "Vorlage ansehen" else "Zum Coach",
            ) {
                if (next == null)
                    plan = data.profile?.proposal(data.weeklyOn(stats.today)) ?: draft("Ganzkörper")
                else go(2)
            }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(
            when {
                live != null -> "Live"
                done != null -> "Abgeschlossen"
                rest -> "Nächster Termin"
                scheduled != null -> "Heute geplant"
                else -> "Ohne Plan"
            }
        )
        Heading(live?.name ?: done?.name ?: next?.second?.name ?: "Freies Training", 26)
        if (next != null && live == null) {
            val items = data.targetsOf(next.second.id)
            Hint(
                (if (done != null) "Danach · " + next.second.name + " · " else "") +
                    next.first.short() +
                    " · " +
                    items.size +
                    " Übungen · ca. " +
                    items.sumOf { it.goal.minutes() } +
                    " Min."
            )
        }
        Primary(
            when {
                live != null -> "Training fortsetzen"
                done != null -> "Ergebnis ansehen"
                rest -> "Training ansehen"
                else -> "Training starten"
            },
            play = done == null,
        ) {
            when {
                live != null -> go(1)
                done != null -> open(done.id)
                rest -> go(1)
                else -> vm.runAction({ go(1) }) { start(scheduled) }
            }
        }
    }
    HorizontalDivider(color = Line)
    WeekStrip(stats)
    if (data.profile?.showWeight == true)
        Route(
            "Gewicht eintragen",
            data.weights
                .maxByOrNull { it.day }
                ?.let { it.grams.kgText() + " kg · " + it.day.calendar().short() },
        ) {
            weigh = true
        }
    ReportLink(stats, vm)
    if (data.profile?.setup == "later" && live == null) {
        Route("Ziel wählen") { goals = true }
        TextButton({
            vm.runAction { dao.save(requireNotNull(data.profile).copy(setup = "done")) }
        }) {
            Text("Später in den Einstellungen")
        }
    }
    if (goals) Goals(data, vm) { goals = false }
    if (weigh) Weigh(data, vm) { weigh = false }
    plan?.let { PlanEditor(it, data, vm) { plan = null } }
}

@Composable
fun Coach(stats: Analysis, vm: GymViewModel, go: (Int) -> Unit) {
    val data = stats.data
    val phase = data.phase
    val ids =
        (listOfNotNull(phase?.focus) + stats.efforts.asReversed().map { it.exercise }).distinct()
    var selected by remember(phase?.id) { mutableStateOf<String?>(null) }
    val exercise = selected?.takeIf { it in ids } ?: ids.firstOrNull()
    val tip = remember(stats, exercise) { stats.focusTip(exercise) }
    var goals by remember { mutableStateOf(false) }
    var time by remember { mutableStateOf(false) }
    Title("Coach")
    if (ids.size > 1 && data.live == null) ExerciseChoice(data, ids, exercise) { selected = it }
    if (data.live != null)
        CoachFace(
            "Training läuft.",
            "Schließe deine Einheit ab, um den nächsten Vergleich zu sehen.",
            button = "Weitertrainieren",
        ) {
            go(1)
        }
    else if (tip != null) {
        val name = data.exercise(tip.exercise).name
        val milestone = phase?.takeIf { it.focus == tip.exercise }?.milestone(tip.last, name)
        if (milestone != null)
            CoachFace(
                "Deine Etappe.",
                milestone,
                phase.goalKg!!.fmt() + " kg · " + phase.count + " × " + phase.reps,
            )
        Buddy { TipBody(stats, tip, vm) }
    } else {
        val paused = data.phases.any { it.status == PAUSED }
        CoachFace(
            if (paused) "Ziel pausiert." else "Dein Fokus.",
            when {
                paused -> "Du kannst deine Zielphase jederzeit wieder aufnehmen."
                exercise != null ->
                    "Wiederhole " +
                        data.exercise(exercise).label +
                        " mit vollständigen Arbeitssätzen und notiere deine Reserve."
                else ->
                    "Wähle eine Übung, deren Entwicklung du beobachten möchtest. Nach zwei vergleichbaren Einheiten prüfe ich deine Last."
            },
            button = "Ziele öffnen",
        ) {
            goals = true
        }
    }
    Route(phase?.mode ?: "Persönliche Ziele", phase?.focus?.let { data.exercise(it).label }) {
        goals = true
    }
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
            if (active < weeks.size && data.days.isEmpty())
                Text("Ein fester Termin kann dir helfen, regelmäßig zu trainieren.")
        }
    }
    WeekStrip(stats)
    val days = data.profile?.availableDays().orEmpty()
    if (
        days.isNotEmpty() &&
            (days.size < data.weeklyOn(stats.today) || data.days.any { it.weekday !in days })
    )
        Route("Verfügbarkeit prüfen", stringResource(R.string.conflict)) { goals = true }
    ReportLink(stats, vm)
    if (data.days.isNotEmpty())
        Route("Zeitplanung öffnen", "Termine, Dauer und Kurzversionen") { time = true }
    else Route("Training planen", "Lege deine ersten Termine fest.") { go(1) }
    val focus = exercise
    if (focus != null || (data.profile?.showWeight == true && data.weights.isNotEmpty()))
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
    if (goals) Goals(data, vm) { goals = false }
    if (time) TimePreview(stats, vm) { time = false }
}
