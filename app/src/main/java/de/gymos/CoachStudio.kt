package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.*
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.*

@Composable
fun VoiceControls(data: Snapshot, vm: GymViewModel) {
    val o = data.options
    Choices(listOf("Mild", "Normal", "Intensiv"), o.intensity) { x ->
        vm.runAction { changeOptions { it.copy(intensity = x) } }
    }
    Toggle("Impuls in Trainingserinnerungen", o.motivationAlerts) { x ->
        vm.runAction { changeOptions { it.copy(motivationAlerts = x) } }
    }
}

@Composable
fun keepReading(a: Analysis, vm: GymViewModel, result: WorkoutSession? = null): Reading {
    val r = remember(a, result) { a.reading(result) }
    val o = a.data.options
    LaunchedEffect(r.key, r.token, o.memory, o.quotes) {
        if (o.memory && o.quotes && o.seen[r.key]?.lastOrNull() != r.token)
            vm.runAction {
                changeOptions { current ->
                    val list = current.seen[r.key].orEmpty()
                    if (!current.memory || list.lastOrNull() == r.token) current
                    else current.copy(seen = current.seen + (r.key to (list + r.token).takeLast(4)))
                }
            }
    }
    return r
}

@Composable
fun Memory(a: Analysis, vm: GymViewModel, close: () -> Unit) {
    val d = a.data
    val o = d.options
    Sheet("Coach-Gedächtnis", close) {
        Title("Deine Auswahl")
        Hint(
            "Lokal auf diesem Gerät. Feedback beeinflusst die Textauswahl. Trainingswerte bleiben unverändert."
        )
        Toggle("Vorlieben merken", o.memory) { x ->
            vm.runAction { changeOptions { it.copy(memory = x) } }
        }
        if (o.memory) {
            Label("Erfahrung")
            Choices(listOf("Offen", "Einstieg", "Erfahren"), o.experience.ifBlank { "Offen" }) { v
                ->
                vm.runAction { changeOptions { it.copy(experience = v) } }
            }
            Hint("Letztes Thema · " + o.topic.ifBlank { "Noch keines" })
            if (o.topic.isNotEmpty())
                Action("Thema vergessen") { vm.runAction { changeOptions { it.copy(topic = "") } } }
            Hint("${o.seen.values.sumOf{it.size}} Impulse · ${o.taste.size} Bewertungen")
            o.taste.keys.forEach { key ->
                val index = key.substringBefore("-").toIntOrNull()
                Route(
                    (index?.let { edition.getOrNull(it)?.first() } ?: "Impuls") +
                        " · " +
                        (if (o.taste[key] == 1) "Mehr davon" else "Weniger"),
                    "Bewertung entfernen",
                ) {
                    vm.runAction { changeOptions { it.copy(taste = it.taste - key) } }
                }
            }
        }
        Label("Aus deinen Trainingsdaten")
        Hint(
            "${d.decisions.count{!it.rejected}} angenommen · ${d.decisions.count{it.rejected}} verworfen · ${o.starred.size} Favoriten · ${o.machines.size} Geräteprofile"
        )
        d.decisions
            .sortedByDescending { it.created }
            .take(5)
            .forEach {
                Text(
                    d.exercise(it.exercise).name +
                        " · " +
                        when {
                            it.rejected -> "Verworfen"
                            it.resultSession == null -> "Vorgemerkt"
                            else -> it.outcome(a).label
                        }
                )
            }
        Confirm(
            "Vorlieben zurücksetzen",
            "Textverlauf, Erfahrung, Thema und Bewertungen löschen?",
        ) {
            vm.runAction {
                changeOptions {
                    it.copy(seen = emptyMap(), taste = emptyMap(), topic = "", experience = "")
                }
            }
        }
    }
}

private data class CoachQuestionRun(val question: Question, val choice: CoachChoice, val serial: Long)

@Composable
fun Ask(a: Analysis, vm: GymViewModel, go: (Int) -> Unit, close: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var run by remember { mutableStateOf<CoachQuestionRun?>(null) }
    var serial by remember { mutableLongStateOf(0L) }
    val query = run?.question
    var previous by remember { mutableStateOf<Question?>(null) }
    var dialog by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    val selected by vm.coachChoice.collectAsState()
    var interpreting by remember { mutableStateOf(false) }
    var cancelExplanation by remember { mutableStateOf(false) }
    val submittedRun = run
    val selectedAtComposition = selected
    val answer by
        produceState<Answer?>(null, submittedRun, selectedAtComposition, cancelExplanation) {
            interpreting = false
            value = null
            val request = submittedRun ?: return@produceState
            val verified = withContext(Dispatchers.Default) { LocalCoach.ask(a, request.question) }
            value = verified
            // Source revisions are captured only by an explicit question/selection.
            // A mode change cancels this producer and can never send the old question again.
            if (cancelExplanation || run?.serial != request.serial || request.choice != selectedAtComposition ||
                request.choice != vm.coachChoice.value || request.choice.source == CoachSource.OFFLINE)
                return@produceState
            interpreting = true
            try {
                val explanation = vm.explainCoach(request.choice, verified, a)
                if (explanation != null && run?.serial == request.serial && request.choice == vm.coachChoice.value)
                    value = verified.copy(onlineExplanation = explanation)
            } finally { interpreting = false }
        }
    fun submit(question: Question) {
        cancelExplanation = false
        serial += 1
        run = CoachQuestionRun(question, vm.coachChoice.value, serial)
    }
    fun send(raw: String) {
        if (raw.isBlank()) return
        focus.clearFocus()
        val last = answer?.context ?: previous
        val follow =
            raw.lowercase().trim().let {
                it.startsWith("und ") ||
                    it.startsWith("warum") ||
                    it.startsWith("beim ") ||
                    it.startsWith("letzte") ||
                    it.startsWith("gestern")
            }
        previous = last
        submit(if (follow && last != null) last.copy(text = raw) else Question(raw))
        text = ""
    }
    Sheet("Frag deinen Coach", close) {
        Label(when (selected.source) {
            CoachSource.DEVICE -> "Geräte-KI · lokal"
            CoachSource.CLOUD_BETA -> "Cloud-KI · Beta"
            CoachSource.CLOUD_OWNER -> "Cloud-KI · Entwicklertest"
            CoachSource.OFFLINE -> "Offline-Coach"
        })
        if (query == null) {
            Title("Was willst du wissen?")
            val chips =
                listOf(
                    "Wie lief mein Training?",
                    "Bin ich stärker geworden?",
                    "Ich habe nur 20 Minuten",
                    "Welche Muskelgruppe fehlt laut Plan?",
                )
            val options = a.data.options
            val suggested =
                when {
                    !options.memory -> null
                    options.topic == "Balance" -> chips[3]
                    options.topic == "Plan" -> chips[2]
                    options.topic == "Bilanz" -> chips[0]
                    options.experience == "Erfahren" -> chips[1]
                    options.experience == "Einstieg" -> "Was soll ich heute trainieren?"
                    else -> null
                }
            (listOfNotNull(suggested) + chips).distinct().take(4).forEach { chip ->
                Route(chip) { send(chip) }
            }
        }
        query?.let { q ->
            TextButton({
                text = q.text
                run = null
            }) {
                Text(q.text + "  ✎")
            }
            answer?.let { ans ->
                Panel {
                    Label(ans.kind)
                    Text(ans.text, fontSize = 17.sp, lineHeight = 25.sp)
                }
                ans.onlineExplanation?.takeIf { run?.choice == selected && !cancelExplanation }?.let { explanation ->
                    Panel {
                        Label(if (run?.choice?.source == CoachSource.DEVICE) "KI-Einordnung · auf Gerät" else "KI-Einordnung · Cloud")
                        Text(explanation, fontSize = 17.sp, lineHeight = 25.sp)
                    }
                }
                if (interpreting && !cancelExplanation && run?.choice == selected) {
                    Hint(if (run?.choice?.source == CoachSource.DEVICE) "Deine Geräte-KI ordnet die Fakten ein …" else "Die Cloud-KI ordnet die Zusammenfassung ein …")
                    TextButton({ cancelExplanation = true }) { Text("Abbrechen") }
                }
                if (run?.choice != selected) Hint("Für die neue Coach-Auswahl stelle die Frage erneut.")
                ans.options.forEach { e -> Route(e.label) { submit(q.copy(exercise = e.id)) } }
                if (ans.evidence.isNotEmpty())
                    Route("Grundlage ansehen", "${ans.evidence.size} Übungsblöcke") {
                        dialog = "Belege"
                    }
                if (ans.destination.isNotBlank())
                    Action(ans.destination) {
                        when (ans.destination) {
                            "Training",
                            "Verlauf" -> {
                                close()
                                go(if (ans.destination == "Training") 1 else 3)
                            }
                            else -> dialog = ans.destination
                        }
                    }
                if (a.data.options.memory && ans.context.intent.isNotEmpty())
                    TextButton({
                        vm.runAction { changeOptions { it.copy(topic = ans.context.intent) } }
                    }) {
                        Text("Thema merken")
                    }
            } ?: LinearProgressIndicator()
        }
        OutlinedTextField(
            text,
            { text = it.take(350) },
            Modifier.fillMaxWidth(),
            label = { Text("Deine Frage") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send(text) }),
        )
        Primary("Fragen", text.isNotBlank()) { send(text) }
        if (query != null)
            TextButton({
                run = null
                previous = null
                text = ""
                dialog = ""
            }) {
                Text("Neue Unterhaltung")
            }
        Hint(if (selected.source == CoachSource.DEVICE || selected.source == CoachSource.OFFLINE)
            "Dein Fragetext bleibt auf diesem Gerät."
            else "Dein Fragetext bleibt lokal. In freigegebenen Cloud-Fragen werden nur ausgewählte Fakten übertragen.")
    }
    when (dialog) {
        "Belege" ->
            Sheet("Grundlage", { dialog = "" }) {
                Hint(
                    "Bestätigte Arbeitssätze · Gewicht × Wiederholungen. Aufwärmsätze sind ausgeschlossen."
                )
                answer?.evidence?.asReversed()?.take(50)?.forEach { e ->
                    Label(e.day.short() + " · " + e.session.name)
                    Heading(a.data.exercise(e.exercise).label)
                    Text(
                        e.work.joinToString("\n") {
                            it.performance + " · RIR " + (it.rir ?: "offen")
                        }
                    )
                }
            }
        "Gewicht" -> Weigh(a.data, vm) { dialog = "" }
        "Muskelgruppen" -> MuscleMap(a) { dialog = "" }
        "Plan prüfen" -> PlanReview(a.data, vm) { dialog = "" }
        "Kurzversion" ->
            if (a.data.live != null || a.next != null)
                Preparation(a, if (a.data.live == null) a.next?.second else null, vm) {
                    dialog = ""
                }
    }
}

@Composable
fun MonthReview(a: Analysis, close: () -> Unit) {
    val current = YearMonth.from(a.today)
    var selected by rememberSaveable { mutableStateOf(current.toString()) }
    val month = minOf(YearMonth.parse(selected), current)
    val oldest =
        minOf(
            current.minusMonths(1),
            a.history.minOfOrNull { YearMonth.from(it.start.date(a.zone)) } ?: current,
        )
    val end = minOf(month.atEndOfMonth(), a.today)
    val phase =
        if (month == current) a.data.phase
        else a.data.phases.filter { it.since <= end.toEpochDay() }.maxByOrNull { it.since }
    val from = maxOf(month.atDay(1), phase?.since?.calendar() ?: month.atDay(1))
    val all = a.efforts.filter { it.day in from..end }
    val id = phase?.focus ?: all.lastOrNull()?.exercise
    val latest = all.lastOrNull { it.exercise == id }
    Sheet("Monatsbilanz", close) {
        Heading(month.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale.GERMAN)), 26)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton({ selected = month.minusMonths(1).toString() }, enabled = month > oldest) {
                Text("Vormonat")
            }
            TextButton({ selected = month.plusMonths(1).toString() }, enabled = month < current) {
                Text("Folgemonat")
            }
        }
        Label(from.short() + " – " + end.short())
        Heading("${all.map { it.session.id }.distinct().size} Einheiten mit Arbeitssätzen", 26)
        if (latest == null) {
            Hint(
                if (all.isEmpty()) "Keine bestätigten Arbeitssätze in diesem Zeitraum."
                else "Für deinen Schwerpunkt fehlen in diesem Zeitraum Arbeitssätze."
            )
            return@Sheet
        }
        Heading(a.data.exercise(latest.exercise).label)
        val rows =
            a.history
                .asReversed()
                .filter { it.day == latest.session.day && it.start.date(a.zone) in from..end }
                .mapNotNull { a.data.attempt(it, latest.exercise) }
        val last = rows.lastOrNull()
        val same =
            rows.filter {
                it.complete &&
                    it.goal == last?.goal &&
                    it.load == last.load &&
                    it.sets.map { r -> r.rir } == last.sets.map { r -> r.rir }
            }
        if (last?.complete == true && same.size > 1) {
            Chart(
                "Wiederholungen bei " + last.load!!.fmt() + " kg",
                "Wdh.",
                same.map {
                    Point(
                        it.session.start.date(a.zone).short(),
                        it.reps.sum().toDouble(),
                        it.reps.joinToString("/"),
                    )
                },
            )
            Text(
                "Zuletzt ${last.reps.sum()} statt ${same.first().reps.sum()} Wdh. · gleiche Variante und Satzvorgabe."
            )
            Hint(
                if (last.sets.any { it.rir == null })
                    "Reserve unbekannt. Erfasse sie beim nächsten Mal."
                else "Wiederhole die Leistung kontrolliert."
            )
        } else
            Hint(
                "Ausgangsbasis · für den Vergleich erneut mit gleicher Variante, Last und Reserve trainieren."
            )
    }
}
