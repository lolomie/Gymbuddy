package de.gymos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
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
private fun CoachQuestionFrame(close: () -> Unit, body: @Composable ColumnScope.() -> Unit, composer: @Composable ColumnScope.() -> Unit) {
    Dialog(close, DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(Modifier.fillMaxHeight().safeDrawingPadding().imePadding().widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 16.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton(close, modifier = Modifier.heightIn(min = 48.dp)) { Text("Zurück") }
                        Text("Coach", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    }
                    BoxWithConstraints(Modifier.weight(1f)) {
                        if (maxHeight < 280.dp) Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            body(); composer()
                        } else Column(Modifier.fillMaxSize()) {
                            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = body)
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = composer)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun Ask(a: Analysis, vm: GymViewModel, go: (Int) -> Unit, close: () -> Unit) = Ask(a, vm, go, null, close)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun Ask(a: Analysis, vm: GymViewModel, go: (Int) -> Unit, onlineKnowledgeClient: OnlineKnowledgeClient?, close: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var run by remember { mutableStateOf<CoachQuestionRun?>(null) }
    var serial by remember { mutableLongStateOf(0L) }
    val query = run?.question
    var previous by remember { mutableStateOf<Question?>(null) }
    var dialog by remember { mutableStateOf("") }
    var onlineKnowledgeOpen by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val selected by vm.coachChoice.collectAsState()
    val deviceStatus by vm.deviceCoachState.collectAsState()
    val conversationStatus by vm.cloudConversation.status.collectAsState()
    var conversationChoice by remember { mutableStateOf<CoachChoice?>(null) }
    var interpreting by remember { mutableStateOf(false) }
    var attemptedDevice by remember { mutableStateOf(false) }
    var cancelExplanation by remember { mutableStateOf(false) }
    val submittedRun = run
    val selectedAtComposition = selected
    val answer by
        produceState<Answer?>(null, submittedRun, selectedAtComposition, cancelExplanation) {
            interpreting = false
            attemptedDevice = false
            value = null
            val request = submittedRun ?: return@produceState
            val verified = try { withContext(Dispatchers.Default) { LocalCoach.ask(a, request.question) } }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {
                value = Answer("Unbekannt", "Die lokale Auswertung konnte gerade nicht erstellt werden. Deine Trainingsdaten sind unverändert.", Question(""))
                return@produceState
            } catch (_: LinkageError) {
                // A failed class initializer in the local analysis must not close the activity.
                value = Answer("Unbekannt", "Die lokale Auswertung konnte gerade nicht erstellt werden. Deine Trainingsdaten sind unverändert.", Question(""))
                return@produceState
            }
            value = verified
            // Source revisions are captured only by an explicit question/selection.
            // A mode change cancels this producer and can never send the old question again.
            if (cancelExplanation || run?.serial != request.serial || request.choice != selectedAtComposition ||
                request.choice != vm.coachChoice.value || request.choice.source == CoachSource.OFFLINE)
                return@produceState
            if (request.choice.source == CoachSource.DEVICE) {
                attemptedDevice = try { verified.deviceCoachPrompt(a.data, request.question) != null } catch (_: Exception) { false }
                if (!attemptedDevice) return@produceState
            }
            interpreting = true
            try {
                val explanation = vm.explainCoach(request.choice, verified, a, request.question)
                if (explanation != null && run?.serial == request.serial && request.choice == vm.coachChoice.value)
                    value = verified.copy(onlineExplanation = explanation)
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { value = verified }
            finally { interpreting = false }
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
    CoachQuestionFrame(close, body = {
        Text(when (selected.source) {
            CoachSource.DEVICE -> "Geräte-KI ausgewählt · lokal"
            CoachSource.CLOUD_BETA -> "Cloud-KI · Beta"
            CoachSource.CLOUD_OWNER -> "Cloud-KI · Entwicklertest"
            CoachSource.OFFLINE -> "Offline-Coach"
        }, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (BuildConfig.ONLINE_KNOWLEDGE_PREVIEW && onlineKnowledgeClient != null) Route("Online-Wissenscoach", "Optionale allgemeine Themen · keine Trainingsdaten") { onlineKnowledgeOpen = true }
        if (query == null) {
            Heading("Was möchtest du wissen?", 24)
            val chips =
                listOf(
                    "Wie lief mein Training?",
                    "Bin ich stärker geworden?",
                    "Ich habe nur 20 Minuten",
                    "Welche Muskelgruppe fehlt laut Plan?",
                )
            val options = a.data.options
            val conclusionChip = "Trainingsfazit meiner letzten Einheit"
            val suggested =
                when {
                    !options.memory -> null
                    options.topic == "Balance" -> chips[3]
                    options.topic == "Plan" -> chips[2]
                    options.topic == "Bilanz" -> chips[0]
                    options.topic == "Fazit" -> conclusionChip
                    options.experience == "Erfahren" -> chips[1]
                    options.experience == "Einstieg" -> "Was soll ich heute trainieren?"
                    else -> null
                }
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                (listOfNotNull(suggested) + listOf(chips[0], conclusionChip) + chips.drop(1)).distinct().take(3).forEach { chip ->
                    AssistChip(onClick = { send(chip) }, label = { Text(chip) }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
        }
        query?.let { q ->
            Surface(Modifier.align(Alignment.End).widthIn(max = 520.dp), shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
                TextButton(onClick = { text = q.text; run = null }, modifier = Modifier.heightIn(min = 48.dp)) {
                    Text(q.text + " · Bearbeiten", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            answer?.let { ans ->
                val greeting = ans.kind == "Begrüßung"
                val publicSources = CoachEvidenceRegistry.sourcesFor(ans)
                val sourced = publicSources.isNotEmpty()
                val generated = ans.onlineExplanation?.takeIf { run?.choice == selected && !cancelExplanation }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val sourceText = when {
                        generated != null && greeting -> "Generierte Antwort · auf deinem Gerät"
                        ans.painStop -> "Sicherheitshinweis · lokal"
                        sourced -> "Geprüftes Offline-Wissen"
                        ans.kind == "Trainingswissen" -> "Allgemeiner Offline-Hinweis · ohne Einzelquelle"
                        ans.evidence.isNotEmpty() -> "Deine Trainingsdaten · geprüft"
                        else -> "Offline-Coach"
                    }
                    Text(sourceText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(if (greeting && generated != null) generated else ans.text, style = MaterialTheme.typography.bodyLarge, lineHeight = 26.sp)
                    if (!greeting && generated != null) {
                        Text(if (sourced) "KI-Einordnung · nicht einzeln quellengeprüft" else if (run?.choice?.source == CoachSource.DEVICE) "KI-Einordnung · lokal" else "KI-Einordnung · Cloud", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(generated, style = MaterialTheme.typography.bodyLarge, lineHeight = 25.sp)
                    }
                }
                if (selected.source == CoachSource.DEVICE && run?.choice == selected && attemptedDevice && !interpreting && !cancelExplanation && generated == null)
                    Hint("Keine freigegebene Geräte-KI-Antwort. Geprüfte Offline-Antwort angezeigt.")
                if (selected.source == CoachSource.DEVICE && run?.choice == selected && !attemptedDevice &&
                    !interpreting && !cancelExplanation && generated == null && ans.evidence.isNotEmpty())
                    Hint("Deine Trainingsauswertung basiert auf bestätigten Daten. Geräte-KI ergänzt nur allgemeine, quellenbasierte Wissensthemen.")
                if (interpreting && !cancelExplanation && run?.choice == selected) {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(if (run?.choice?.source == CoachSource.DEVICE) "Geräte-KI wird geprüft und vorbereitet …" else "KI antwortet …", style = MaterialTheme.typography.bodySmall)
                        }
                        TextButton({ cancelExplanation = true }) { Text("Abbrechen") }
                    }
                }
                if (run?.choice != selected) {
                    if (run?.choice?.source == CoachSource.DEVICE && !deviceStatus.enabled && deviceStatus.message != null)
                        Hint(deviceStatus.message.orEmpty())
                    else Hint("Für die neue Coach-Auswahl stelle die Frage erneut.")
                }
                ans.options.forEach { e -> Route(e.label) { submit(q.copy(exercise = e.id)) } }
                if (ans.evidence.isNotEmpty())
                    TextButton({ dialog = "Belege" }) { Text("Grundlage ansehen · ${ans.evidence.size}") }
                if (sourced) {
                    TextButton({ dialog = "Wissensquellen Antwort" }) { Text("Quellen ansehen · ${publicSources.size}") }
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
        TextButton({ dialog = "Wissensquellen Alle" }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Wissensquellen") }
    }, composer = {
        OutlinedTextField(
            text,
            { text = it.take(350) },
            Modifier.fillMaxWidth(),
            label = { Text("Deine Frage") },
            placeholder = { Text("Frag deinen Coach …") },
            maxLines = 3,
            shape = RoundedCornerShape(18.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { send(text) }),
            trailingIcon = {
                IconButton(onClick = { send(text) }, enabled = text.isNotBlank(), modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Frage senden")
                }
            },
        )
        if (conversationStatus == CloudCoachBetaStatus.ENABLED && vm.canSendConversation(selected))
            TextButton({ focus.clearFocus(); conversationChoice = selected }) { Text("Cloud-Frage vorbereiten") }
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
            else "Fragetext bleibt lokal. Cloud-KI erhält nur freigegebene Fakten.")
    })
    if (onlineKnowledgeOpen && BuildConfig.ONLINE_KNOWLEDGE_PREVIEW && onlineKnowledgeClient != null) OnlineKnowledgeSheet(onlineKnowledgeClient) { onlineKnowledgeOpen = false }
    conversationChoice?.let { captured ->
        CloudConversationSheet(vm, a, initial = text, captured = captured) { conversationChoice = null }
    }
    when (dialog) {
        "Wissensquellen Antwort" -> Sheet("Quellen zu dieser Antwort", { dialog = "" }) {
            CoachEvidenceList(answer?.let { CoachEvidenceRegistry.sourcesFor(it).map { source -> source.id } }.orEmpty(), uriHandler::openUri)
        }
        "Wissensquellen Alle" -> Sheet("Wissensquellen", { dialog = "" }) {
            CoachEvidenceList(CoachEvidenceRegistry.all.keys.toList(), uriHandler::openUri)
        }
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
