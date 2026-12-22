package de.gymos

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.*
import java.time.*

val Advice.message
    get() =
        when (this) {
            Advice.BASE -> R.string.basis
            Advice.CHECK -> R.string.check_load
            Advice.HOLD -> R.string.hold
            Advice.UNKNOWN -> R.string.unknown
            Advice.ONE -> R.string.one
            Advice.RAISE -> R.string.raise
            Advice.STEP -> R.string.step
            Advice.MAINTAIN -> R.string.maintain
            Advice.UNSURE -> R.string.unsure
        }

@Composable
fun Buddy(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        color = Raised,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shape = coachShape,
    ) {
        Column(Modifier.padding(gutter), verticalArrangement = Arrangement.spacedBy(grid)) {
            Label(stringResource(R.string.buddy))
            content()
        }
    }
}

@Composable
fun MentorCard(stats: Analysis, vm: GymViewModel, review: Review? = null) {
    val data = stats.data
    val latest =
        stats.efforts.lastOrNull { data.phase?.focus == null || it.exercise == data.phase?.focus }
    val tip =
        if (review != null) review.tip
        else latest?.let { stats.tipFor(it.exercise, it.session.day) }
    val limited = data.profile?.availableDays()?.size ?: 0
    val conflict =
        limited > 0 &&
            (limited < data.weeklyOn(stats.today) ||
                data.activeDays.any { it.weekday !in data.profile!!.availableDays() })
    var goals by remember { mutableStateOf(false) }
    var editor by remember { mutableStateOf<PlanDraft?>(null) }
    val missed = review?.missed
    val decision = data.decisions.find { it.key == tip?.key }
    if (goals) Goals(data, vm) { goals = false }
    editor?.let { PlanEditor(it, data, vm) { editor = null } }
    val paused = data.phases.any { it.status == PAUSED } && data.phase == null
    if (
        review == null &&
            (paused ||
                data.live != null ||
                tip == null ||
                tip.evidence.isEmpty() ||
                decision?.rejected == true)
    )
        return
    Buddy {
        when {
            data.live != null -> Text(stringResource(R.string.continue_work))
            paused -> Hint("Dein Ziel pausiert. Dein Verlauf bleibt erhalten.")
            tip == null || tip.evidence.isEmpty() -> {
                Text(stringResource(R.string.incomplete))
                Action("Fokusübung wählen") { goals = true }
            }
            tip.reason == Advice.BASE -> TipBody(stats, tip, vm)
            conflict -> {
                Text(stringResource(R.string.conflict))
                Action("Verfügbarkeit prüfen") { goals = true }
            }
            missed != null -> {
                Heading(missed.name + " · " + weekdays[missed.weekday - 1])
                Text(stringResource(R.string.missed))
                Action("Termin prüfen") {
                    data.activeDays
                        .find { it.id == missed.dayId }
                        ?.let { day -> editor = data.edit(data.plans.first { it.id == day.plan }) }
                }
            }
            decision?.rejected == true ->
                Hint(
                    "Vorschlag verworfen. Nach dem nächsten Vergleich gibt es eine neue Einschätzung."
                )
            else -> TipBody(stats, tip, vm)
        }
    }
}

@Composable
fun TipBody(stats: Analysis, tip: Tip, vm: GymViewModel) {
    val data = stats.data
    var why by remember(tip.key) { mutableStateOf(false) }
    val decision = data.decisions.find { it.key == tip.key }
    var detail by remember { mutableStateOf<WorkoutSession?>(null) }
    val prior = tip.last
    val source = prior.session.day
    val valid =
        stats.tipFor(tip.exercise, source).key == tip.key &&
            data.compatibleDay(source, tip.exercise, prior.goal)
    Label(data.exercise(tip.exercise).label)
    if (tip.kg != null && valid && decision == null) {
        Heading(
            tip.kg.fmt() +
                " kg · " +
                if (tip.reps.distinct().size == 1) "${tip.reps.size} × ${tip.reps.first()}"
                else tip.reps.joinToString(" / "),
            30,
        )
    }
    if (prior.sets.isNotEmpty())
        Panel {
            Hint("Zuletzt · " + prior.session.start.date(stats.zone).short())
            if (prior.complete)
                Heading(prior.load!!.fmt() + " kg × " + prior.reps.joinToString(" / "), 20)
            else Text(prior.sets.joinToString { it.performance })
        }
    if (valid || decision?.resultSession != null) Text(stringResource(tip.reason.message))
    else Hint("Dieser Vergleich gehört zu einem früheren Stand.")
    if (decision != null && !decision.rejected) {
        val linked = stats.history.find { it.id == decision.resultSession }
        if (linked != null) TrialResults(stats, linked)
        else if (valid && decision.resultSession == null)
            Text(
                "Vorgemerkt · " +
                    decision.load.fmt() +
                    " kg · " +
                    decision.rows().joinToString(" / ")
            )
    }
    Route("Datengrundlage ansehen", "${tip.evidence.size} Einheiten · Vergleich und Reserve") {
        why = true
    }
    if (valid && tip.kg != null && decision == null && data.live == null) {
        Primary("Für nächste Einheit merken") {
            vm.runAction { decide(tip, tip.kg, tip.reps, false) }
        }
        TextButton({ why = true }) { Text("Anpassen oder verwerfen") }
    }
    if (why)
        Sheet("Warum dieses Ziel?", { why = false }) {
            Label(data.exercise(tip.exercise).label)
            Heading(stringResource(tip.reason.message), 22)
            Text(
                "Ziel · " +
                    prior.goal.count +
                    " × " +
                    prior.goal.low +
                    "–" +
                    prior.goal.high +
                    " Wdh."
            )
            if (tip.reason == Advice.RAISE || tip.reason == Advice.STEP) {
                val step = prior.goal.step
                Hint(
                    "Gewichtsschritt · " +
                        step.fmt() +
                        " kg · " +
                        (step / requireNotNull(prior.load) * 100).fmt() +
                        " % der letzten Last"
                )
            }
            tip.evidence.forEach { attempt ->
                Panel(Modifier.clickable { detail = attempt.session }) {
                    Heading(
                        attempt.session.start.date(stats.zone).short() +
                            " · " +
                            attempt.session.name,
                        17,
                    )
                    attempt.sets.forEachIndexed { i, row ->
                        Text(
                            "Satz ${i+1} · " +
                                row.performance +
                                " · Reserve " +
                                (row.rir ?: "offen")
                        )
                    }
                }
            }
            detail?.let { session -> Evidence(stats, session) { detail = null } }
            if (!valid)
                Hint("Der Vergleich hat sich geändert. Prüfe den aktuellen Vorschlag unter Heute.")
            else if (decision == null && tip.kg != null && data.live == null) {
                var edit by remember { mutableStateOf(false) }
                var kg by remember { mutableStateOf(tip.kg.input()) }
                var reps by remember { mutableStateOf(tip.reps.map { it.toString() }) }
                Hint(
                    "Einmalig für die nächste passende Einheit · " +
                        prior.session.name +
                        ". Der Basisplan bleibt erhalten."
                )
                Heading(prior.load!!.fmt() + " → " + kg + " kg")
                Text(prior.reps.joinToString(" / ") + " → " + reps.joinToString(" / "))
                if (edit) {
                    Field("Gewicht", kg, number = true) { kg = it }
                    reps.forEachIndexed { i, v ->
                        Field("Satz ${i+1}", v, number = true) {
                            reps = reps.toMutableList().apply { set(i, it) }
                        }
                    }
                }
                Primary(
                    "Einmalig übernehmen",
                    (kg.decimal() ?: 0.0) in 0.01..3000.0 && reps.all { it.toIntOrNull() in 1..500 },
                ) {
                    vm.runAction({ why = false }) {
                        decide(tip, kg.decimal()!!, reps.map { it.toInt() }, false)
                    }
                }
                Action("Anpassen") { edit = true }
                TextButton({
                    vm.runAction({ why = false }) { decide(tip, tip.kg, tip.reps, true) }
                }) {
                    Text("Verwerfen")
                }
            }
        }
}

@Composable
fun Evidence(stats: Analysis, session: WorkoutSession, close: () -> Unit) {
    Sheet(session.name, close) {
        Label(session.start.date(stats.zone).short())
        stats.data.movesOf(session.id).forEach { move ->
            Heading(stats.data.exercise(move.exercise).label)
            if (move.skipped) Hint("Übersprungen")
            stats.data
                .setsOf(move.id)
                .filter { it.confirmed }
                .forEachIndexed { i, set ->
                    Text(
                        "Satz ${i+1} · " +
                            set.kind +
                            " · " +
                            set.performance +
                            " · Reserve " +
                            (set.rir ?: "offen")
                    )
                }
        }
    }
}

@Composable
fun TrialResults(stats: Analysis, session: WorkoutSession) {
    stats.data.decisions
        .filter { it.resultSession == session.id && !it.rejected }
        .forEach { d ->
            val attempt = stats.data.attempt(session, d.exercise)
            val source =
                stats.history.find { it.id == d.source }?.let { stats.data.attempt(it, d.exercise) }
            val outcome = d.outcome(stats)
            source?.let { Hint("Zuvor · " + it.sets.joinToString { row -> row.performance }) }
            val phase = stats.data.phase
            val hit =
                outcome == Outcome.FULL &&
                    phase?.focus == d.exercise &&
                    phase.goalKg == attempt?.load &&
                    phase.goalKg != null &&
                    attempt != null &&
                    phase.gaps(attempt.sets).all { it == 0 }
            Heading(
                stats.data.exercise(d.exercise).name +
                    " · " +
                    if (hit) "Etappenziel erreicht" else outcome.label,
                22,
            )
            Hint("Ziel · " + d.load.fmt() + " kg · " + d.rows().joinToString(" / "))
            Text(
                "Ergebnis · " + (attempt?.sets?.joinToString { it.performance } ?: "Übung geändert")
            )
            if (outcome == Outcome.PART || outcome == Outcome.MISS)
                Hint("Erhöhe vorerst nicht. Prüfe den letzten Satz.")
        }
}

@Composable
fun ReportLink(stats: Analysis, vm: GymViewModel, initial: LocalDate = stats.defaultReport()) {
    var show by remember { mutableStateOf(false) }
    var monday by remember(initial) { mutableStateOf(initial) }
    if (stats.history.isEmpty() && stats.data.weights.isEmpty() && stats.data.activeDays.isEmpty())
        return
    Route(
        "Wochenrückblick",
        stats.count.toString() + " / " + stats.data.weeklyOn(stats.today) + " Einheiten",
    ) {
        show = true
    }
    LaunchedEffect(stats.data.live?.id) { if (stats.data.live != null) show = false }
    if (show)
        Sheet("Wochenrückblick", { show = false }) {
            val review = remember(stats, monday) { stats.review(monday) }
            if (stats.data.live == null) NextWeek(stats, vm)
            Label(
                (if (review.from != monday) "Seit deinem Start · " else "") +
                    review.from.short() +
                    " – " +
                    review.until.minusDays(1).short()
            )
            Heading(review.sessions.size.toString() + (review.goal?.let { " von $it" } ?: ""), 40)
            Hint(
                if (review.sessions.size == 1) "Einheit abgeschlossen"
                else "Einheiten abgeschlossen"
            )
            review.goal?.let { Track(review.sessions.size.toFloat() / it) }
            val highlights = stats.records.filter { it.effort.session in review.sessions }
            if (highlights.isNotEmpty()) {
                Label("Neue Bestleistungen")
                Records(stats, highlights.take(3))
            }
            val phase = stats.data.phase
            phase?.focus?.let { id ->
                val firstHit =
                    stats.series(id, review.tip?.last?.session?.day).firstOrNull { a ->
                        a.complete && phase.goalKg != null && phase.gaps(a.sets).all { it == 0 }
                    }
                if (firstHit?.session in review.sessions)
                    Heading("Etappenziel erreicht · " + stats.data.exercise(id).name)
            }
            Text("${review.sessions.map{it.start.date(stats.zone)}.distinct().size} Trainingstage")
            review.planned
                ?.takeIf { it.isNotEmpty() }
                ?.let { Text("${review.matched} von ${it.size} geplanten Terminen getroffen") }
            val duration = review.sessions.sumOf { it.end!! - it.start } / 60000
            Text(
                "$duration Minuten · " +
                    stats.efforts
                        .filter { it.session in review.sessions }
                        .sumOf { it.volume }
                        .fmt() +
                    " kg"
            )
            if (stats.data.profile?.showWeight == true) {
                val entries =
                    stats.data.weights
                        .filter {
                            it.day.calendar() >= review.from && it.day.calendar() < review.until
                        }
                        .sortedBy { it.day }
                if (entries.isNotEmpty()) {
                    var expanded by remember(monday) { mutableStateOf(false) }
                    val mean =
                        java.lang.String.format(
                            java.util.Locale.GERMANY,
                            "%.1f",
                            entries.map { it.grams }.average() / 1000,
                        )
                    TextButton({ expanded = !expanded }) {
                        Text("Ø " + mean + " kg · " + entries.size + " Messtage ›")
                    }
                    if (expanded)
                        entries.forEach {
                            Text(it.day.calendar().short() + " · " + it.grams.kgText() + " kg")
                        }
                }
            }
            review.tip?.evidence?.lastOrNull()?.let { a ->
                Label("Deine Fokusleistung")
                Text(
                    stats.data.exercise(review.tip.exercise).label +
                        " · " +
                        a.sets.joinToString { it.performance }
                )
            }
            if (review.goal != null && review.from == monday && review.sessions.size < review.goal)
                Hint(
                    "Abstand zum Wochenziel · " +
                        (review.goal - review.sessions.size) +
                        " Einheiten"
                )
            var detail by remember(monday) { mutableStateOf<WorkoutSession?>(null) }
            review.sessions.forEach { session ->
                TextButton({ detail = session }) {
                    Text(session.start.date(stats.zone).short() + " · " + session.name + " ›")
                }
                TrialResults(stats, session)
            }
            detail?.let { session -> Evidence(stats, session) { detail = null } }
            Label("Dein nächster Schritt")
            MentorCard(stats, vm, review)
            if (monday == stats.defaultReport()) {
                val id = review.tip?.exercise
                val showWeight =
                    stats.data.profile?.showWeight == true && stats.data.weights.isNotEmpty()
                if (id != null || showWeight) {
                    var expand by remember(monday) { mutableStateOf(false) }
                    Action(
                        if (expand) "Ausblick schließen" else "Aktuelle Entwicklung und Ausblick"
                    ) {
                        expand = !expand
                    }
                    if (expand) {
                        Label("Stand " + stats.today.short())
                        if (id != null) ForceTrend(stats, id)
                        if (showWeight) BodyTrend(stats.data, stats.today)
                    }
                }
            }
            if (monday == stats.defaultReport() && stats.data.activeDays.isNotEmpty()) {
                var time by remember { mutableStateOf(false) }
                Action("Nächste Woche planen") { time = true }
                if (time)
                    TimePreview(stats, vm) {
                        time = false
                        if (vm.data.value?.live != null) show = false
                    }
            }
            if (
                stats.history.any { it.start.date(stats.zone) < monday } ||
                    stats.data.weights.any { it.day.calendar() < monday }
            )
                Action("Vorherige Woche") { monday = monday.minusWeeks(1) }
            if (monday < stats.week) Action("Neuere Woche") { monday = monday.plusWeeks(1) }
        }
}
